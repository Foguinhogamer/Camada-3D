package com.example.data

import android.content.Context
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlin.random.Random

class CamadaRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("Faça login com Google para continuar.")

    fun isVerifiedStoreAdmin(): Boolean {
        val user = auth.currentUser ?: return false
        return user.isEmailVerified && user.email == DEFAULT_SELLER_EMAIL
    }

    // --- ORDERS ---
    fun observeMyOrders(userId: String): Flow<List<OrderRecord>> = flow {
        require(userId.isNotBlank()) { "UID inválido" }
        val path = "orders"
        emitAll(
            db.collection(path)
                .whereEqualTo("userId", userId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        OrderRecord::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    logStreamError(error, OperationType.LIST, path, userId)
                    throw error
                }
        )
    }

    fun observeAllOrdersForAdmin(userId: String): Flow<List<OrderRecord>> = flow {
        val path = "orders"
        emitAll(
            db.collection(path)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        OrderRecord::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    logStreamError(error, OperationType.LIST, path, userId)
                    throw error
                }
        )
    }

    suspend fun createOrder(
        customerName: String,
        customerPhone: String,
        customerEmail: String,
        recipientEmail: String,
        deliveryType: DeliveryType,
        address: String,
        cep: String,
        paymentMethod: PaymentMethod,
        notes: String,
        cartItems: List<CartItem>,
        shippingFee: Double,
        emailDispatched: Boolean
    ): Result<OrderRecord> {
        var docPath = "orders"
        return try {
            val uid = requireUserId()
            val cleanName = customerName.trim().take(100)
            val cleanPhone = customerPhone.trim().take(30)
            val cleanCustomerEmail = customerEmail.trim().take(120)
            val cleanRecipient = recipientEmail.trim().ifBlank { DEFAULT_SELLER_EMAIL }.take(120)
            val cleanAddress = address.trim().take(300)
            val cleanCep = cep.trim().take(20)
            val cleanNotes = notes.trim().take(600)

            require(cleanName.length >= 2) { "Informe seu nome completo (mín. 2 letras)." }
            require(cleanPhone.length >= 8) { "Informe um telefone ou WhatsApp válido." }
            require(cleanRecipient.length >= 5 && cleanRecipient.contains("@")) {
                "E-mail de destino inválido."
            }
            require(cartItems.isNotEmpty()) { "Adicione ao menos 1 produto à sacola." }
            require(cartItems.size <= 30) { "Limite de 30 itens por pedido." }

            val orderItems = cartItems.map { it.toOrderItem() }
            val subtotal = orderItems.sumOf { it.lineTotal }.coerceIn(0.0, 1_000_000.0)
            val effectiveShipping = if (deliveryType == DeliveryType.ENTREGA) {
                shippingFee.coerceIn(0.0, 10_000.0)
            } else {
                0.0
            }
            val total = (subtotal + effectiveShipping).coerceIn(0.0, 1_010_000.0)
            val orderCode = "C3D-${Random.nextInt(1000, 9999)}"

            val docRef = db.collection("orders").document()
            docPath = docRef.path

            val payload = mutableMapOf<String, Any>(
                "userId" to uid,
                "orderCode" to orderCode,
                "customerName" to cleanName,
                "customerPhone" to cleanPhone,
                "recipientEmail" to cleanRecipient,
                "deliveryType" to deliveryType.name,
                "paymentMethod" to paymentMethod.name,
                "items" to orderItems.map { it.toMap() },
                "subtotal" to subtotal,
                "shippingFee" to effectiveShipping,
                "total" to total,
                "status" to OrderStatus.ENVIADO.name,
                "emailDispatched" to emailDispatched,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (cleanCustomerEmail.isNotEmpty()) payload["customerEmail"] = cleanCustomerEmail
            if (cleanAddress.isNotEmpty()) payload["address"] = cleanAddress
            if (cleanCep.isNotEmpty()) payload["cep"] = cleanCep
            if (cleanNotes.isNotEmpty()) payload["notes"] = cleanNotes

            docRef.set(payload).await()

            Result.success(
                OrderRecord(
                    id = docRef.id,
                    userId = uid,
                    orderCode = orderCode,
                    customerName = cleanName,
                    customerPhone = cleanPhone,
                    customerEmail = cleanCustomerEmail,
                    recipientEmail = cleanRecipient,
                    deliveryType = deliveryType.name,
                    address = cleanAddress,
                    cep = cleanCep,
                    paymentMethod = paymentMethod.name,
                    notes = cleanNotes,
                    items = orderItems,
                    subtotal = subtotal,
                    shippingFee = effectiveShipping,
                    total = total,
                    status = OrderStatus.ENVIADO.name,
                    emailDispatched = emailDispatched,
                    createdAt = Timestamp.now(),
                    updatedAt = Timestamp.now()
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateOrderStatus(
        orderId: String,
        newStatus: OrderStatus,
        emailDispatched: Boolean? = null
    ): Result<Unit> {
        var docPath = "orders/$orderId"
        return try {
            requireUserId()
            require(orderId.isNotBlank()) { "ID de pedido inválido." }
            val docRef = db.collection("orders").document(orderId)
            docPath = docRef.path
            val updates = mutableMapOf<String, Any>(
                "status" to newStatus.name,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (emailDispatched != null) updates["emailDispatched"] = emailDispatched
            docRef.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun markOrderEmailDispatched(orderId: String): Result<Unit> {
        var docPath = "orders/$orderId"
        return try {
            requireUserId()
            if (orderId.isBlank()) return Result.success(Unit)
            val docRef = db.collection("orders").document(orderId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "emailDispatched" to true,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    // --- PRODUCTS ---
    fun observePublishedProducts(userId: String): Flow<List<ProductRecord>> = flow {
        val path = "products"
        emitAll(
            db.collection(path)
                .whereEqualTo("published", true)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        ProductRecord::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    logStreamError(error, OperationType.LIST, path, userId)
                    throw error
                }
        )
    }

    fun observeMyProducts(userId: String): Flow<List<ProductRecord>> = flow {
        require(userId.isNotBlank()) { "UID inválido" }
        val path = "products"
        emitAll(
            db.collection(path)
                .whereEqualTo("ownerId", userId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        ProductRecord::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    logStreamError(error, OperationType.LIST, path, userId)
                    throw error
                }
        )
    }

    suspend fun saveProduct(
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
        featured: Boolean
    ): Result<String> {
        var docPath = "products"
        return try {
            val uid = requireUserId()
            val cleanName = name.trim().take(100)
            val cleanSku = sku.trim().ifBlank { "C3D-${Random.nextInt(100, 999)}" }.take(30)
            val cleanDesc = description.trim().take(600)
            val cleanLayer = layerHeight.trim().ifBlank { "0.16mm" }.take(20)
            val cleanMaterials = materials.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(6)
                .ifEmpty { listOf("PLA") }
            val validImageKey = imageKey.takeIf { it in setOf("vase", "organizer", "dragon", "hero") } ?: "vase"

            require(cleanName.length >= 2) { "Nome do produto deve ter ao menos 2 caracteres." }
            require(cleanDesc.length >= 2) { "Informe uma breve descrição da peça." }
            require(price > 0.0 && price <= 100_000.0) { "Informe um preço válido em R$." }
            require(printTimeHours > 0.0 && printTimeHours <= 500.0) { "Informe um tempo estimado de impressão válido." }

            val isAdmin = isVerifiedStoreAdmin()

            if (existingId.isNullOrBlank()) {
                val docRef = db.collection("products").document()
                docPath = docRef.path
                val payload = mapOf(
                    "ownerId" to uid,
                    "name" to cleanName,
                    "sku" to cleanSku,
                    "category" to category.name,
                    "description" to cleanDesc,
                    "price" to price,
                    "printTimeHours" to printTimeHours,
                    "layerHeight" to cleanLayer,
                    "materials" to cleanMaterials,
                    "imageKey" to validImageKey,
                    "availableStock" to availableStock,
                    "published" to isAdmin,
                    "featured" to featured,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
                Result.success(docRef.id)
            } else {
                val docRef = db.collection("products").document(existingId)
                docPath = docRef.path
                val updates = mutableMapOf<String, Any>(
                    "name" to cleanName,
                    "sku" to cleanSku,
                    "category" to category.name,
                    "description" to cleanDesc,
                    "price" to price,
                    "printTimeHours" to printTimeHours,
                    "layerHeight" to cleanLayer,
                    "materials" to cleanMaterials,
                    "imageKey" to validImageKey,
                    "availableStock" to availableStock,
                    "featured" to featured,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (isAdmin) updates["published"] = true
                docRef.update(updates).await()
                Result.success(existingId)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, if (existingId.isNullOrBlank()) OperationType.CREATE else OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteProduct(productId: String): Result<Unit> {
        var docPath = "products/$productId"
        return try {
            requireUserId()
            require(productId.isNotBlank()) { "ID inválido." }
            val docRef = db.collection("products").document(productId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    // --- STORE CONFIG ---
    fun observeStoreConfig(userId: String): Flow<StoreConfig> = flow {
        require(userId.isNotBlank()) { "UID inválido" }
        val path = "users/$userId/settings/store"
        emitAll(
            db.collection("users").document(userId)
                .collection("settings").document("store")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObject(
                        StoreConfig::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ) ?: StoreConfig(userId = userId)
                }
                .catch { error ->
                    logStreamError(error, OperationType.GET, path, userId)
                    throw error
                }
        )
    }

    suspend fun saveStoreConfig(config: StoreConfig): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/settings/store"
        return try {
            val uid = requireUserId()
            val cleanStoreName = config.storeName.trim().take(80)
            val cleanEmail = config.sellerEmail.trim().take(120)
            val cleanWhatsapp = config.whatsapp.trim().take(30)
            val cleanPix = config.pixKey.trim().take(120)
            val cleanPickup = config.pickupAddress.trim().take(240)
            val cleanShipping = config.shippingFee.coerceIn(0.0, 5_000.0)

            require(cleanStoreName.length >= 2) { "Informe o nome do estúdio." }
            require(cleanEmail.length >= 5 && cleanEmail.contains("@")) {
                "Informe um e-mail válido para receber os pedidos."
            }

            val docRef = db.collection("users").document(uid)
                .collection("settings").document("store")
            docPath = docRef.path

            val payload = mutableMapOf<String, Any>(
                "userId" to uid,
                "storeName" to cleanStoreName,
                "sellerEmail" to cleanEmail,
                "shippingFee" to cleanShipping,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (cleanWhatsapp.isNotEmpty()) payload["whatsapp"] = cleanWhatsapp
            if (cleanPix.isNotEmpty()) payload["pixKey"] = cleanPix
            if (cleanPickup.isNotEmpty()) payload["pickupAddress"] = cleanPickup

            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    private fun logStreamError(
        error: Throwable,
        operationType: OperationType,
        path: String,
        uid: String
    ) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) return
        val toLog = firestoreError ?: (error as? Exception)
        if (toLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(toLog, operationType, path)
        }
    }
}
