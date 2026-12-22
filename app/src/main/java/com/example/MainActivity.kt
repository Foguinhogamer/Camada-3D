package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.auth.AuthScreen
import com.example.auth.signOutGoogle
import com.example.data.CamadaRepository
import com.example.data.OrderRecord
import com.example.ui.CamadaViewModel
import com.example.ui.components.OrderConfirmationDialog
import com.example.ui.screens.AtelierScreen
import com.example.ui.screens.CartCheckoutScreen
import com.example.ui.screens.OrdersScreen
import com.example.ui.screens.StorefrontScreen
import com.example.ui.theme.Camada3DTheme
import com.example.util.copyOrderSummaryToClipboard
import com.example.util.launchOrderEmailIntent
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

private enum class AppTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    STORE("Vitrine", Icons.Rounded.Storefront, Icons.Outlined.Storefront, "nav_store"),
    CART("Sacola", Icons.Rounded.ShoppingBag, Icons.Outlined.ShoppingBag, "nav_cart"),
    ORDERS("Pedidos", Icons.Rounded.ReceiptLong, Icons.Outlined.ReceiptLong, "nav_orders"),
    ATELIER("Ateliê", Icons.Rounded.Tune, Icons.Outlined.Tune, "nav_atelier")
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            Camada3DTheme {
                CamadaAppRoot()
            }
        }
    }
}

@Composable
private fun CamadaAppRoot() {
    var currentUser by remember { mutableStateOf<FirebaseUser?>(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = { currentUser = Firebase.auth.currentUser })
    } else {
        val uid = user.uid
        key(uid) {
            AuthenticatedStoreShell(user = user)
        }
    }
}

@Composable
private fun AuthenticatedStoreShell(user: FirebaseUser) {
    val uid = user.uid
    val vm: CamadaViewModel = viewModel(
        key = uid,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                CamadaViewModel(
                    repository = CamadaRepository(db),
                    currentUserId = uid,
                    currentUserName = user.displayName ?: "",
                    currentUserEmail = user.email ?: ""
                )
            }
        }
    )

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val snackbarHostState = remember { SnackbarHostState() }

    var activeTabName by rememberSaveable { mutableStateOf(AppTab.STORE.name) }
    val activeTab = AppTab.entries.firstOrNull { it.name == activeTabName } ?: AppTab.STORE

    val storeConfig by vm.storeConfig.collectAsStateWithLifecycle()
    val catalogProducts by vm.catalogProducts.collectAsStateWithLifecycle()
    val searchQuery by vm.searchQuery.collectAsStateWithLifecycle()
    val selectedCategory by vm.selectedCategory.collectAsStateWithLifecycle()
    val cartItems by vm.cartItems.collectAsStateWithLifecycle()
    val cartCount by vm.cartTotalCount.collectAsStateWithLifecycle()
    val cartSubtotal by vm.cartSubtotal.collectAsStateWithLifecycle()
    val adminViewAll by vm.adminOrdersViewAll.collectAsStateWithLifecycle()
    val myOrdersState by vm.myOrdersState.collectAsStateWithLifecycle()
    val adminOrdersState by vm.adminOrdersState.collectAsStateWithLifecycle()
    val myProductsState by vm.myProducts.collectAsStateWithLifecycle()
    val isSubmittingOrder by vm.isSubmittingOrder.collectAsStateWithLifecycle()
    val isSavingProduct by vm.isSavingProduct.collectAsStateWithLifecycle()
    val isSavingConfig by vm.isSavingConfig.collectAsStateWithLifecycle()
    val lastCreatedOrder by vm.lastCreatedOrder.collectAsStateWithLifecycle()

    val visibleOrdersState = if (vm.isStoreAdmin && adminViewAll) {
        adminOrdersState
    } else {
        myOrdersState
    }

    LaunchedEffect(vm) {
        vm.messages.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    if (activeTab != AppTab.STORE) {
        BackHandler {
            activeTabName = AppTab.STORE.name
        }
    }

    fun dispatchEmail(order: OrderRecord) {
        val opened = launchOrderEmailIntent(
            context = context,
            storeName = storeConfig.storeName,
            order = order,
            pixKey = storeConfig.pixKey
        )
        if (opened) {
            vm.markOrderEmailSent(order.id)
        } else {
            copyOrderSummaryToClipboard(
                context = context,
                storeName = storeConfig.storeName,
                order = order,
                pixKey = storeConfig.pixKey
            )
            scope.launch {
                snackbarHostState.showSnackbar(
                    "Nenhum app de e-mail instalado. Resumo copiado para enviar a ${order.recipientEmail}."
                )
            }
        }
    }

    fun copyOrder(order: OrderRecord) {
        copyOrderSummaryToClipboard(
            context = context,
            storeName = storeConfig.storeName,
            order = order,
            pixKey = storeConfig.pixKey
        )
        scope.launch {
            snackbarHostState.showSnackbar("Resumo do pedido #${order.orderCode} copiado!")
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 720.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        windowInsets = WindowInsets.navigationBars,
                        containerColor = MaterialTheme.colorScheme.surface,
                        tonalElevation = 3.dp
                    ) {
                        AppTab.entries.forEach { tab ->
                            val selected = activeTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { activeTabName = tab.name },
                                icon = {
                                    TabIconWithBadge(tab = tab, selected = selected, cartCount = cartCount)
                                },
                                label = { Text(tab.label, maxLines = 1) },
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)
                    ) {
                        AppTab.entries.forEach { tab ->
                            val selected = activeTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { activeTabName = tab.name },
                                icon = {
                                    TabIconWithBadge(tab = tab, selected = selected, cartCount = cartCount)
                                },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    when (activeTab) {
                        AppTab.STORE -> StorefrontScreen(
                            storeConfig = storeConfig,
                            products = catalogProducts,
                            searchQuery = searchQuery,
                            selectedCategory = selectedCategory,
                            onSearchChanged = vm::onSearchQueryChanged,
                            onCategorySelected = vm::onCategorySelected,
                            onAddToCart = vm::addToCart
                        )

                        AppTab.CART -> CartCheckoutScreen(
                            cartItems = cartItems,
                            subtotal = cartSubtotal,
                            storeConfig = storeConfig,
                            defaultUserName = vm.currentUserName,
                            defaultUserEmail = vm.currentUserEmail,
                            isSubmitting = isSubmittingOrder,
                            onUpdateQuantity = vm::updateCartQuantity,
                            onRemoveItem = vm::removeFromCart,
                            onBrowseStore = { activeTabName = AppTab.STORE.name },
                            onSubmitOrder = { name, phone, email, delivery, address, cep, payment, notes ->
                                vm.submitOrder(
                                    customerName = name,
                                    customerPhone = phone,
                                    customerEmail = email,
                                    deliveryType = delivery,
                                    address = address,
                                    cep = cep,
                                    paymentMethod = payment,
                                    notes = notes,
                                    onOrderReadyForEmail = { order ->
                                        dispatchEmail(order)
                                    }
                                )
                            }
                        )

                        AppTab.ORDERS -> OrdersScreen(
                            ordersState = visibleOrdersState,
                            isStoreAdmin = vm.isStoreAdmin,
                            adminViewAll = adminViewAll,
                            onToggleAdminScope = vm::toggleAdminOrdersScope,
                            onBrowseStore = { activeTabName = AppTab.STORE.name },
                            onResendEmail = ::dispatchEmail,
                            onCopySummary = ::copyOrder,
                            onUpdateStatus = vm::updateOrderStatus
                        )

                        AppTab.ATELIER -> AtelierScreen(
                            userName = vm.currentUserName,
                            userEmail = vm.currentUserEmail,
                            isStoreAdmin = vm.isStoreAdmin,
                            storeConfig = storeConfig,
                            myProductsState = myProductsState,
                            isSavingConfig = isSavingConfig,
                            isSavingProduct = isSavingProduct,
                            onSaveStoreConfig = { vm.saveStoreConfig(it) },
                            onSaveProduct = { id, name, sku, cat, desc, price, hours, layer, mats, img, stock, feat, done ->
                                vm.saveProduct(id, name, sku, cat, desc, price, hours, layer, mats, img, stock, feat, done)
                            },
                            onDeleteProduct = vm::deleteProduct,
                            onSignOut = {
                                signOutGoogle(credentialManager = credentialManager, scope = scope)
                            }
                        )
                    }
                }
            }
        }
    }

    lastCreatedOrder?.let { order ->
        OrderConfirmationDialog(
            order = order,
            onOpenEmail = { dispatchEmail(order) },
            onCopySummary = { copyOrder(order) },
            onDismiss = {
                vm.clearLastCreatedOrder()
                activeTabName = AppTab.ORDERS.name
            }
        )
    }
}

@Composable
private fun TabIconWithBadge(
    tab: AppTab,
    selected: Boolean,
    cartCount: Int
) {
    val icon = if (selected) tab.selectedIcon else tab.unselectedIcon
    if (tab == AppTab.CART && cartCount > 0) {
        BadgedBox(
            badge = {
                Badge(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ) {
                    Text(if (cartCount > 99) "99+" else "$cartCount")
                }
            }
        ) {
            Icon(imageVector = icon, contentDescription = tab.label)
        }
    } else {
        Icon(imageVector = icon, contentDescription = tab.label)
    }
}
