package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.CamadaRepository
import com.example.data.CartItem
import com.example.data.DEFAULT_SELLER_EMAIL
import com.example.data.DEFAULT_SHIPPING_FEE
import com.example.data.DEFAULT_STORE_NAME
import com.example.data.DeliveryType
import com.example.data.FilamentSwatch
import com.example.data.OrderRecord
import com.example.data.OrderStatus
import com.example.data.PaymentMethod
import com.example.data.ProductCategory
import com.example.data.ProductRecord
import com.example.data.ScaleOption
import com.example.data.StarterCatalog
import com.example.data.StoreConfig
import com.example.data.UiState
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class CamadaViewModel(
    private val repository: CamadaRepository,
    val currentUserId: String,
    val currentUserName: String,
    val currentUserEmail: String
) : ViewModel() {

    val isStoreAdmin: Boolean = repository.isVerifiedStoreAdmin()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedCategory = MutableStateFlow<ProductCategory?>(null)
    val selectedCategory: StateFlow<ProductCategory?> = _selectedCategory.asStateFlow()

    private val _cartItems = MutableStateFlow<List<CartItem>>(emptyList())
    val cartItems: StateFlow<List<CartItem>> = _cartItems.asStateFlow()

    private val _adminOrdersViewAll = MutableStateFlow(isStoreAdmin)
    val adminOrdersViewAll: StateFlow<Boolean> = _adminOrdersViewAll.asStateFlow()

    private val _isSubmittingOrder = MutableStateFlow(false)
    val isSubmittingOrder: StateFlow<Boolean> = _isSubmittingOrder.asStateFlow()

    private val _isSavingProduct = MutableStateFlow(false)
    val isSavingProduct: StateFlow<Boolean> = _isSavingProduct.asStateFlow()

    private val _isSavingConfig = MutableStateFlow(false)
    val isSavingConfig: StateFlow<Boolean> = _isSavingConfig.asStateFlow()

    private val _lastCreatedOrder = MutableStateFlow<OrderRecord?>(null)
    val lastCreatedOrder: StateFlow<OrderRecord?> = _lastCreatedOrder.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    val storeConfig: StateFlow<StoreConfig> = repository.observeStoreConfig(currentUserId)
        .catch { error ->
            if (error.isPureCancellation()) throw error
            emit(
                StoreConfig(
                    userId = currentUserId,
                    storeName = DEFAULT_STORE_NAME,
                    sellerEmail = DEFAULT_SELLER_EMAIL,
                    shippingFee = DEFAULT_SHIPPING_FEE
                )
            )
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = StoreConfig(
                userId = currentUserId,
                storeName = DEFAULT_STORE_NAME,
                sellerEmail = DEFAULT_SELLER_EMAIL,
                shippingFee = DEFAULT_SHIPPING_FEE
            )
        )

    private val publishedProducts: StateFlow<List<ProductRecord>> =
        repository.observePublishedProducts(currentUserId)
            .catch { error ->
                if (error.isPureCancellation()) throw error
                emit(emptyList())
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = emptyList()
            )

    val myProducts: StateFlow<UiState<List<ProductRecord>>> =
        repository.observeMyProducts(currentUserId)
            .map<List<ProductRecord>, UiState<List<ProductRecord>>> { UiState.Success(it) }
            .catch { error ->
                val fsError = error.findFirestoreException()
                if (fsError == null && error is CancellationException) throw error
                emit(UiState.Error((fsError ?: error).message ?: "Erro ao carregar seus produtos."))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = UiState.Loading
            )

    val catalogProducts: StateFlow<List<ProductRecord>> = combine(
        publishedProducts,
        myProducts,
        _selectedCategory,
        _searchQuery
    ) { published, mineState, category, query ->
        val mine = (mineState as? UiState.Success)?.data ?: emptyList()
        val combined = LinkedHashMap<String, ProductRecord>()
        StarterCatalog.forEach { combined[it.id] = it }
        published.forEach { combined[it.id] = it }
        mine.forEach { combined[it.id] = it }

        val normalizedQuery = query.trim().lowercase()
        combined.values.filter { product ->
            val matchesCategory = category == null || product.categoryEnum == category
            val matchesQuery = normalizedQuery.isEmpty() ||
                product.name.lowercase().contains(normalizedQuery) ||
                product.description.lowercase().contains(normalizedQuery) ||
                product.sku.lowercase().contains(normalizedQuery) ||
                product.materials.any { it.lowercase().contains(normalizedQuery) }
            matchesCategory && matchesQuery
        }.sortedWith(
            compareByDescending<ProductRecord> { it.ownerId == currentUserId }
                .thenByDescending { it.featured }
                .thenBy { it.name }
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
        initialValue = StarterCatalog
    )

    val myOrdersState: StateFlow<UiState<List<OrderRecord>>> =
        repository.observeMyOrders(currentUserId)
            .map<List<OrderRecord>, UiState<List<OrderRecord>>> { UiState.Success(it) }
            .catch { error ->
                val fsError = error.findFirestoreException()
                if (fsError == null && error is CancellationException) throw error
                emit(UiState.Error((fsError ?: error).message ?: "Erro ao carregar pedidos."))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = UiState.Loading
            )

    val adminOrdersState: StateFlow<UiState<List<OrderRecord>>> = if (isStoreAdmin) {
        repository.observeAllOrdersForAdmin(currentUserId)
            .map<List<OrderRecord>, UiState<List<OrderRecord>>> { UiState.Success(it) }
            .catch { error ->
                val fsError = error.findFirestoreException()
                if (fsError == null && error is CancellationException) throw error
                emit(UiState.Error((fsError ?: error).message ?: "Erro ao carregar pedidos da loja."))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = UiState.Loading
            )
    } else {
        myOrdersState
    }

    val cartTotalCount: StateFlow<Int> = _cartItems
        .map { items -> items.sumOf { it.quantity } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), 0)

    val cartSubtotal: StateFlow<Double> = _cartItems
        .map { items -> items.sumOf { it.lineTotal } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), 0.0)

    fun onSearchQueryChanged(query: String) {
        _searchQuery.value = query
    }

    fun onCategorySelected(category: ProductCategory?) {
        _selectedCategory.value = category
    }

    fun toggleAdminOrdersScope(viewAll: Boolean) {
        _adminOrdersViewAll.value = viewAll
    }

    fun addToCart(
        product: ProductRecord,
        material: String,
        swatch: FilamentSwatch,
        scale: ScaleOption,
        quantity: Int
    ) {
        if (!product.availableStock) {
            _messages.tryEmit("Esta peça está temporariamente indisponível.")
            return
        }
        val unitPrice = ((product.price * scale.multiplier) * 100.0).toLong() / 100.0
        val cartKey = "${product.id}_${material}_${swatch.name}_${scale.label}"
        val safeQty = quantity.coerceIn(1, 20)
        val current = _cartItems.value.toMutableList()
        val index = current.indexOfFirst { it.cartKey == cartKey }
        if (index >= 0) {
            val existing = current[index]
            current[index] = existing.copy(quantity = (existing.quantity + safeQty).coerceAtMost(50))
        } else {
            if (current.size >= 30) {
                _messages.tryEmit("Limite de 30 itens diferentes por pedido.")
                return
            }
            current.add(
                CartItem(
                    cartKey = cartKey,
                    productId = product.id,
                    productName = product.name,
                    imageKey = product.imageKey,
                    material = material,
                    colorName = swatch.name,
                    colorHex = swatch.hex,
                    scaleLabel = scale.label,
                    unitPrice = unitPrice,
                    quantity = safeQty
                )
            )
        }
        _cartItems.value = current
        _messages.tryEmit("${product.name} adicionado à sacola!")
    }

    fun updateCartQuantity(cartKey: String, delta: Int) {
        val current = _cartItems.value.toMutableList()
        val index = current.indexOfFirst { it.cartKey == cartKey }
        if (index < 0) return
        val newQty = current[index].quantity + delta
        if (newQty <= 0) {
            current.removeAt(index)
        } else {
            current[index] = current[index].copy(quantity = newQty.coerceAtMost(50))
        }
        _cartItems.value = current
    }

    fun removeFromCart(cartKey: String) {
        _cartItems.value = _cartItems.value.filterNot { it.cartKey == cartKey }
    }

    fun clearLastCreatedOrder() {
        _lastCreatedOrder.value = null
    }

    fun submitOrder(
        customerName: String,
        customerPhone: String,
        customerEmail: String,
        deliveryType: DeliveryType,
        address: String,
        cep: String,
        paymentMethod: PaymentMethod,
        notes: String,
        onOrderReadyForEmail: (OrderRecord) -> Unit
    ) {
        val items = _cartItems.value
        if (items.isEmpty()) {
            _messages.tryEmit("Sua sacola está vazia.")
            return
        }
        if (customerName.trim().length < 2) {
            _messages.tryEmit("Preencha seu nome completo.")
            return
        }
        if (customerPhone.trim().length < 8) {
            _messages.tryEmit("Informe seu telefone ou WhatsApp.")
            return
        }
        if (deliveryType == DeliveryType.ENTREGA && address.trim().length < 5) {
            _messages.tryEmit("Informe o endereço de entrega ou escolha Retirada.")
            return
        }

        val config = storeConfig.value
        val recipient = config.sellerEmail.ifBlank { DEFAULT_SELLER_EMAIL }

        viewModelScope.launch {
            _isSubmittingOrder.value = true
            val result = repository.createOrder(
                customerName = customerName,
                customerPhone = customerPhone,
                customerEmail = customerEmail,
                recipientEmail = recipient,
                deliveryType = deliveryType,
                address = address,
                cep = cep,
                paymentMethod = paymentMethod,
                notes = notes,
                cartItems = items,
                shippingFee = config.shippingFee,
                emailDispatched = true
            )
            _isSubmittingOrder.value = false
            result.fold(
                onSuccess = { order ->
                    _cartItems.value = emptyList()
                    _lastCreatedOrder.value = order
                    onOrderReadyForEmail(order)
                },
                onFailure = { error ->
                    _messages.tryEmit(error.localizedMessage ?: "Não foi possível salvar o pedido.")
                }
            )
        }
    }

    fun markOrderEmailSent(orderId: String) {
        viewModelScope.launch {
            repository.markOrderEmailDispatched(orderId)
        }
    }

    fun updateOrderStatus(orderId: String, newStatus: OrderStatus) {
        viewModelScope.launch {
            val result = repository.updateOrderStatus(orderId, newStatus)
            result.fold(
                onSuccess = { _messages.tryEmit("Status atualizado para ${newStatus.label}.") },
                onFailure = { error ->
                    _messages.tryEmit(error.localizedMessage ?: "Não foi possível atualizar o status.")
                }
            )
        }
    }

    fun saveProduct(
        existingId: String?,
        name: String,
        sku: String,
        category: ProductCategory,
        description: String,
        price: Double,
        printTimeHours: Double,
        layerHeight: String,
        materials: List<String>,
        imageKey: String,
        availableStock: Boolean,
        featured: Boolean,
        onSaved: () -> Unit
    ) {
        viewModelScope.launch {
            _isSavingProduct.value = true
            val result = repository.saveProduct(
                existingId = existingId,
                name = name,
                sku = sku,
                category = category,
                description = description,
                price = price,
                printTimeHours = printTimeHours,
                layerHeight = layerHeight,
                materials = materials,
                imageKey = imageKey,
                availableStock = availableStock,
                featured = featured
            )
            _isSavingProduct.value = false
            result.fold(
                onSuccess = {
                    _messages.tryEmit(
                        if (existingId == null) "Produto adicionado ao catálogo!" else "Produto atualizado!"
                    )
                    onSaved()
                },
                onFailure = { error ->
                    _messages.tryEmit(error.localizedMessage ?: "Erro ao salvar produto.")
                }
            )
        }
    }

    fun deleteProduct(productId: String) {
        viewModelScope.launch {
            val result = repository.deleteProduct(productId)
            result.fold(
                onSuccess = { _messages.tryEmit("Produto removido.") },
                onFailure = { error ->
                    _messages.tryEmit(error.localizedMessage ?: "Erro ao remover produto.")
                }
            )
        }
    }

    fun saveStoreConfig(config: StoreConfig, onSaved: () -> Unit = {}) {
        viewModelScope.launch {
            _isSavingConfig.value = true
            val result = repository.saveStoreConfig(config)
            _isSavingConfig.value = false
            result.fold(
                onSuccess = {
                    _messages.tryEmit("Configurações da loja salvas!")
                    onSaved()
                },
                onFailure = { error ->
                    _messages.tryEmit(error.localizedMessage ?: "Erro ao salvar configurações.")
                }
            )
        }
    }

    private fun Throwable.findFirestoreException(): FirebaseFirestoreException? =
        generateSequence(this) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()

    private fun Throwable.isPureCancellation(): Boolean =
        this is CancellationException && this.findFirestoreException() == null

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
