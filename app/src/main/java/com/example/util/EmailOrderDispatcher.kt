package com.example.util

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.annotation.DrawableRes
import com.example.R
import com.example.data.DeliveryType
import com.example.data.OrderRecord
import com.google.firebase.Timestamp
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Locale

private val brLocale = Locale.forLanguageTag("pt-BR")

fun formatBrl(value: Double): String {
    val formatter = NumberFormat.getCurrencyInstance(brLocale)
    return formatter.format(value)
}

fun formatOrderDate(timestamp: Timestamp?): String {
    val date = (timestamp ?: Timestamp.now()).toDate()
    val formatter = SimpleDateFormat("dd/MM/yyyy 'às' HH:mm", brLocale)
    return formatter.format(date)
}

@DrawableRes
fun resolveProductDrawable(imageKey: String): Int = when (imageKey) {
    "vase" -> R.drawable.img_prod_vase
    "organizer" -> R.drawable.img_prod_organizer
    "dragon" -> R.drawable.img_prod_dragon
    "hero" -> R.drawable.img_hero_studio
    else -> R.drawable.img_prod_vase
}

fun buildOrderEmailSubject(storeName: String, order: OrderRecord): String =
    "[$storeName] Pedido #${order.orderCode} - ${order.customerName}"

fun buildOrderEmailBody(
    storeName: String,
    order: OrderRecord,
    pixKey: String = ""
): String = buildString {
    appendLine("NOVO PEDIDO — ${storeName.uppercase(brLocale)}")
    appendLine("Código: #${order.orderCode}")
    appendLine("Data: ${formatOrderDate(order.createdAt)}")
    appendLine("Status: ${order.statusEnum.label}")
    appendLine()
    appendLine("── DADOS DO CLIENTE ──")
    appendLine("Nome: ${order.customerName}")
    appendLine("WhatsApp/Telefone: ${order.customerPhone}")
    if (order.customerEmail.isNotBlank()) {
        appendLine("E-mail do cliente: ${order.customerEmail}")
    }
    appendLine("Modalidade: ${order.deliveryEnum.label}")
    if (order.deliveryEnum == DeliveryType.ENTREGA) {
        if (order.cep.isNotBlank()) appendLine("CEP: ${order.cep}")
        if (order.address.isNotBlank()) appendLine("Endereço: ${order.address}")
    }
    appendLine("Pagamento: ${order.paymentEnum.label}")
    if (order.paymentEnum.name == "PIX" && pixKey.isNotBlank()) {
        appendLine("Chave PIX da loja: $pixKey")
    }
    appendLine()
    appendLine("── ITENS DE IMPRESSÃO 3D ──")
    order.items.forEachIndexed { idx, item ->
        appendLine("${idx + 1}. ${item.productName} (x${item.quantity})")
        appendLine("   Material: ${item.material} | Cor: ${item.colorName} | Escala: ${item.scaleLabel}")
        appendLine("   Unitário: ${formatBrl(item.unitPrice)} | Subtotal: ${formatBrl(item.lineTotal)}")
    }
    appendLine()
    appendLine("── RESUMO FINANCEIRO ──")
    appendLine("Subtotal: ${formatBrl(order.subtotal)}")
    appendLine("Frete: ${if (order.shippingFee > 0) formatBrl(order.shippingFee) else "Grátis / Retirada"}")
    appendLine("TOTAL: ${formatBrl(order.total)}")
    if (order.notes.isNotBlank()) {
        appendLine()
        appendLine("── OBSERVAÇÕES / LINK STL ──")
        appendLine(order.notes)
    }
    appendLine()
    appendLine("Enviado pelo app $storeName.")
}

/**
 * Opens the user's installed email client pre-addressed to [order.recipientEmail].
 * Returns true if an email/share activity was launched successfully.
 */
fun launchOrderEmailIntent(
    context: Context,
    storeName: String,
    order: OrderRecord,
    pixKey: String = ""
): Boolean {
    val recipient = order.recipientEmail.trim()
    val subject = buildOrderEmailSubject(storeName, order)
    val body = buildOrderEmailBody(storeName, order, pixKey)

    val mailtoUri = Uri.parse(
        "mailto:${Uri.encode(recipient)}?subject=${Uri.encode(subject)}&body=${Uri.encode(body)}"
    )
    val mailtoIntent = Intent(Intent.ACTION_SENDTO, mailtoUri).apply {
        putExtra(Intent.EXTRA_EMAIL, arrayOf(recipient))
        putExtra(Intent.EXTRA_SUBJECT, subject)
        putExtra(Intent.EXTRA_TEXT, body)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    return try {
        context.startActivity(Intent.createChooser(mailtoIntent, "Enviar pedido para $recipient"))
        true
    } catch (_: ActivityNotFoundException) {
        val fallbackIntent = Intent(Intent.ACTION_SEND).apply {
            type = "message/rfc822"
            putExtra(Intent.EXTRA_EMAIL, arrayOf(recipient))
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, body)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(Intent.createChooser(fallbackIntent, "Enviar pedido por e-mail"))
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
    }
}

fun copyOrderSummaryToClipboard(
    context: Context,
    storeName: String,
    order: OrderRecord,
    pixKey: String = ""
) {
    val text = buildOrderEmailBody(storeName, order, pixKey)
    val clipboard = context.getSystemService(ClipboardManager::class.java)
    clipboard?.setPrimaryClip(ClipData.newPlainText("Pedido ${order.orderCode}", text))
}
