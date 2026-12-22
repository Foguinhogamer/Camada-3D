package com.example.data

import androidx.annotation.Keep
import androidx.compose.ui.graphics.Color
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

const val DEFAULT_SELLER_EMAIL = "alisonsinho1605@gmail.com"
const val DEFAULT_STORE_NAME = "Camada 3D"
const val DEFAULT_SHIPPING_FEE = 18.0

enum class ProductCategory(val label: String) {
    DECORACAO("Decoração"),
    SETUP("Mesa & Setup"),
    COLECIONAVEIS("Colecionáveis"),
    UTILITARIOS("Utilitários"),
    SOB_MEDIDA("Sob medida");

    companion object {
        fun fromRaw(raw: String): ProductCategory =
            entries.firstOrNull { it.name == raw } ?: DECORACAO
    }
}

enum class DeliveryType(val label: String, val subtitle: String) {
    RETIRADA("Retirada", "Sem frete · combine o horário"),
    ENTREGA("Entrega / Envio", "Correios ou motoboy local");

    companion object {
        fun fromRaw(raw: String): DeliveryType =
            entries.firstOrNull { it.name == raw } ?: ENTREGA
    }
}

enum class PaymentMethod(val label: String) {
    PIX("PIX"),
    CARTAO("Cartão"),
    DINHEIRO("Dinheiro");

    companion object {
        fun fromRaw(raw: String): PaymentMethod =
            entries.firstOrNull { it.name == raw } ?: PIX
    }
}

enum class OrderStatus(val label: String) {
    ENVIADO("Enviado"),
    EM_IMPRESSAO("Em impressão"),
    PRONTO("Pronto"),
    ENTREGUE("Entregue"),
    CANCELADO("Cancelado");

    companion object {
        fun fromRaw(raw: String): OrderStatus =
            entries.firstOrNull { it.name == raw } ?: ENVIADO
    }
}

data class FilamentSwatch(
    val name: String,
    val hex: String,
    val color: Color
)

val FilamentSwatches = listOf(
    FilamentSwatch("Terracota", "#D95326", Color(0xFFD95326)),
    FilamentSwatch("Grafite", "#262B33", Color(0xFF262B33)),
    FilamentSwatch("Marfim", "#F3EDE2", Color(0xFFF3EDE2)),
    FilamentSwatch("Esmeralda", "#1E7E6C", Color(0xFF1E7E6C)),
    FilamentSwatch("Cobre Silk", "#B87344", Color(0xFFB87344)),
    FilamentSwatch("Areia", "#C8B8A2", Color(0xFFC8B8A2)),
    FilamentSwatch("Azul Noite", "#274166", Color(0xFF274166)),
    FilamentSwatch("Oliva", "#6A7A59", Color(0xFF6A7A59))
)

data class ScaleOption(
    val label: String,
    val multiplier: Double
)

val ScaleOptions = listOf(
    ScaleOption("75% (Compacto)", 0.85),
    ScaleOption("100% (Padrão)", 1.0),
    ScaleOption("125% (Grande)", 1.35),
    ScaleOption("150% (Extra)", 1.7)
)

@Keep
@IgnoreExtraProperties
data class ProductRecord(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val name: String = "",
    val sku: String = "",
    val category: String = ProductCategory.DECORACAO.name,
    val description: String = "",
    val price: Double = 0.0,
    val printTimeHours: Double = 2.0,
    val layerHeight: String = "0.16mm",
    val materials: List<String> = listOf("PLA", "PETG"),
    val imageKey: String = "vase",
    val availableStock: Boolean = true,
    val published: Boolean = false,
    val featured: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val categoryEnum: ProductCategory
        get() = ProductCategory.fromRaw(category)
}

@Keep
@IgnoreExtraProperties
data class OrderItem(
    val productId: String = "",
    val productName: String = "",
    val material: String = "PLA",
    val colorName: String = "Terracota",
    val colorHex: String = "#D95326",
    val scaleLabel: String = "100% (Padrão)",
    val quantity: Long = 1L,
    val unitPrice: Double = 0.0
) {
    val lineTotal: Double
        get() = unitPrice * quantity.toDouble()

    fun toMap(): Map<String, Any> = mapOf(
        "productId" to productId,
        "productName" to productName,
        "material" to material,
        "colorName" to colorName,
        "colorHex" to colorHex,
        "scaleLabel" to scaleLabel,
        "quantity" to quantity,
        "unitPrice" to unitPrice
    )
}

@Keep
@IgnoreExtraProperties
data class OrderRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val orderCode: String = "",
    val customerName: String = "",
    val customerPhone: String = "",
    val customerEmail: String = "",
    val recipientEmail: String = DEFAULT_SELLER_EMAIL,
    val deliveryType: String = DeliveryType.ENTREGA.name,
    val address: String = "",
    val cep: String = "",
    val paymentMethod: String = PaymentMethod.PIX.name,
    val notes: String = "",
    val items: List<OrderItem> = emptyList(),
    val subtotal: Double = 0.0,
    val shippingFee: Double = 0.0,
    val total: Double = 0.0,
    val status: String = OrderStatus.ENVIADO.name,
    val emailDispatched: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val statusEnum: OrderStatus
        get() = OrderStatus.fromRaw(status)

    val deliveryEnum: DeliveryType
        get() = DeliveryType.fromRaw(deliveryType)

    val paymentEnum: PaymentMethod
        get() = PaymentMethod.fromRaw(paymentMethod)
}

@Keep
@IgnoreExtraProperties
data class StoreConfig(
    @DocumentId val id: String = "store",
    val userId: String = "",
    val storeName: String = DEFAULT_STORE_NAME,
    val sellerEmail: String = DEFAULT_SELLER_EMAIL,
    val whatsapp: String = "",
    val pixKey: String = DEFAULT_SELLER_EMAIL,
    val pickupAddress: String = "Combine a retirada após confirmação por e-mail",
    val shippingFee: Double = DEFAULT_SHIPPING_FEE,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

data class CartItem(
    val cartKey: String,
    val productId: String,
    val productName: String,
    val imageKey: String,
    val material: String,
    val colorName: String,
    val colorHex: String,
    val scaleLabel: String,
    val unitPrice: Double,
    val quantity: Int
) {
    val lineTotal: Double
        get() = unitPrice * quantity

    fun toOrderItem(): OrderItem = OrderItem(
        productId = productId,
        productName = productName,
        material = material,
        colorName = colorName,
        colorHex = colorHex,
        scaleLabel = scaleLabel,
        quantity = quantity.toLong(),
        unitPrice = unitPrice
    )
}

val StarterCatalog: List<ProductRecord> = listOf(
    ProductRecord(
        id = "starter_vase_spiral",
        ownerId = "camada3d_studio",
        name = "Vaso Espiral Terracota",
        sku = "C3D-VAS01",
        category = ProductCategory.DECORACAO.name,
        description = "Vaso escultural com aletas torcidas e acabamento fosco em camadas finas. Perfeito para flores secas e ambientes minimalistas.",
        price = 79.90,
        printTimeHours = 5.5,
        layerHeight = "0.16mm",
        materials = listOf("PLA", "PETG", "PLA Silk"),
        imageKey = "vase",
        availableStock = true,
        published = true,
        featured = true
    ),
    ProductRecord(
        id = "starter_desk_honeycomb",
        ownerId = "camada3d_studio",
        name = "Organizador Colmeia + Dock",
        sku = "C3D-ORG02",
        category = ProductCategory.SETUP.name,
        description = "Sistema modular hexagonal para canetas, clipes e apoio ergonômico de celular com canaleta oculta para cabo USB.",
        price = 94.90,
        printTimeHours = 7.0,
        layerHeight = "0.20mm",
        materials = listOf("PLA", "PETG", "ABS"),
        imageKey = "organizer",
        availableStock = true,
        published = true,
        featured = true
    ),
    ProductRecord(
        id = "starter_dragon_crystal",
        ownerId = "camada3d_studio",
        name = "Dragão Cristal Articulado",
        sku = "C3D-DRG03",
        category = ProductCategory.COLECIONAVEIS.name,
        description = "Escultura totalmente articulada com escamas geométricas, impressa em filamento bicolor metálico de alto brilho.",
        price = 119.90,
        printTimeHours = 11.5,
        layerHeight = "0.12mm",
        materials = listOf("PLA Silk", "PLA", "Resina"),
        imageKey = "dragon",
        availableStock = true,
        published = true,
        featured = true
    ),
    ProductRecord(
        id = "starter_headset_stand",
        ownerId = "camada3d_studio",
        name = "Suporte Headset Monolito",
        sku = "C3D-HDS04",
        category = ProductCategory.SETUP.name,
        description = "Base pesada com preenchimento interno reforçado e arco suave para proteger a espuma do seu fone gamer ou de estúdio.",
        price = 64.90,
        printTimeHours = 4.5,
        layerHeight = "0.20mm",
        materials = listOf("PETG", "PLA", "ABS"),
        imageKey = "hero",
        availableStock = true,
        published = true,
        featured = false
    ),
    ProductRecord(
        id = "starter_planter_geo",
        ownerId = "camada3d_studio",
        name = "Cachepô Geométrico Low-Poly",
        sku = "C3D-PLT05",
        category = ProductCategory.UTILITARIOS.name,
        description = "Vaso facetado para suculentas e cactos com furo de drenagem opcional. Resistente à umidade em versão PETG.",
        price = 42.90,
        printTimeHours = 3.0,
        layerHeight = "0.20mm",
        materials = listOf("PETG", "PLA"),
        imageKey = "hero",
        availableStock = true,
        published = true,
        featured = false
    ),
    ProductRecord(
        id = "starter_custom_stl",
        ownerId = "camada3d_studio",
        name = "Impressão Sob Medida (STL)",
        sku = "C3D-CST06",
        category = ProductCategory.SOB_MEDIDA.name,
        description = "Reserve sua fila de impressão! Cole o link do seu arquivo STL/3MF nas observações do pedido para receber o orçamento final por e-mail.",
        price = 49.90,
        printTimeHours = 4.0,
        layerHeight = "0.16mm",
        materials = listOf("PLA", "PETG", "ABS", "TPU", "Resina"),
        imageKey = "organizer",
        availableStock = true,
        published = true,
        featured = false
    )
)

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}
