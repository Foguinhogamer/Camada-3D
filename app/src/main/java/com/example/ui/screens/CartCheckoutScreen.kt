package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.LocalShipping
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.CartItem
import com.example.data.DEFAULT_SELLER_EMAIL
import com.example.data.DeliveryType
import com.example.data.PaymentMethod
import com.example.data.StoreConfig
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.FilamentColorDot
import com.example.ui.components.parseHexColor
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.util.formatBrl
import com.example.util.resolveProductDrawable

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CartCheckoutScreen(
    cartItems: List<CartItem>,
    subtotal: Double,
    storeConfig: StoreConfig,
    defaultUserName: String,
    defaultUserEmail: String,
    isSubmitting: Boolean,
    onUpdateQuantity: (String, Int) -> Unit,
    onRemoveItem: (String) -> Unit,
    onBrowseStore: () -> Unit,
    onSubmitOrder: (
        customerName: String,
        customerPhone: String,
        customerEmail: String,
        deliveryType: DeliveryType,
        address: String,
        cep: String,
        paymentMethod: PaymentMethod,
        notes: String
    ) -> Unit,
    modifier: Modifier = Modifier
) {
    var customerName by rememberSaveable { mutableStateOf(defaultUserName) }
    var customerPhone by rememberSaveable { mutableStateOf("") }
    var customerEmail by rememberSaveable { mutableStateOf(defaultUserEmail) }
    var deliveryTypeName by rememberSaveable { mutableStateOf(DeliveryType.ENTREGA.name) }
    var address by rememberSaveable { mutableStateOf("") }
    var cep by rememberSaveable { mutableStateOf("") }
    var paymentName by rememberSaveable { mutableStateOf(PaymentMethod.PIX.name) }
    var notes by rememberSaveable { mutableStateOf("") }

    val deliveryType = DeliveryType.fromRaw(deliveryTypeName)
    val paymentMethod = PaymentMethod.fromRaw(paymentName)
    val shippingFee = if (deliveryType == DeliveryType.ENTREGA) storeConfig.shippingFee else 0.0
    val total = subtotal + shippingFee
    val recipientEmail = storeConfig.sellerEmail.ifBlank { DEFAULT_SELLER_EMAIL }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            Column(
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
            ) {
                Text(
                    text = "Sacola & Pedido",
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Preencha seus dados para enviar o pedido direto ao e-mail da loja.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (cartItems.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Rounded.ShoppingBag,
                    title = "Sua sacola está vazia",
                    subtitle = "Escolha uma peça na vitrine, defina cor e material e finalize enviando por e-mail.",
                    actionLabel = "Explorar vitrine",
                    onAction = onBrowseStore,
                    modifier = Modifier.widthIn(max = 640.dp)
                )
            }
        } else {
            items(cartItems, key = { it.cartKey }) { item ->
                CartLineCard(
                    item = item,
                    onIncrement = { onUpdateQuantity(item.cartKey, 1) },
                    onDecrement = { onUpdateQuantity(item.cartKey, -1) },
                    onRemove = { onRemoveItem(item.cartKey) },
                    modifier = Modifier.widthIn(max = 640.dp)
                )
            }

            // Checkout Form Card
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(22.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .widthIn(max = 640.dp)
                        .fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Seus dados para o pedido",
                            style = MaterialTheme.typography.titleLarge
                        )

                        // Destination Email Info Pill
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Email,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Será enviado para $recipientEmail",
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    maxLines = 2
                                )
                            }
                        }

                        OutlinedTextField(
                            value = customerName,
                            onValueChange = { customerName = it },
                            label = { Text("Nome completo *") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("checkout_name_input")
                        )

                        OutlinedTextField(
                            value = customerPhone,
                            onValueChange = { customerPhone = it },
                            label = { Text("WhatsApp / Telefone *") },
                            placeholder = { Text("(11) 99999-9999") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("checkout_phone_input")
                        )

                        OutlinedTextField(
                            value = customerEmail,
                            onValueChange = { customerEmail = it },
                            label = { Text("Seu e-mail (opcional)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("checkout_email_input")
                        )

                        Text(
                            text = "Entrega ou retirada",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            DeliveryType.entries.forEach { option ->
                                val selected = deliveryType == option
                                FilterChip(
                                    selected = selected,
                                    onClick = { deliveryTypeName = option.name },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = if (option == DeliveryType.RETIRADA) {
                                                Icons.Rounded.Storefront
                                            } else {
                                                Icons.Rounded.LocalShipping
                                            },
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    },
                                    label = { Text(option.label) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.secondary,
                                        selectedLabelColor = MaterialTheme.colorScheme.onSecondary,
                                        selectedLeadingIconColor = MaterialTheme.colorScheme.onSecondary
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("delivery_${option.name.lowercase()}")
                                )
                            }
                        }

                        if (deliveryType == DeliveryType.ENTREGA) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = cep,
                                    onValueChange = { cep = it },
                                    label = { Text("CEP") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.weight(0.42f)
                                )
                                OutlinedTextField(
                                    value = address,
                                    onValueChange = { address = it },
                                    label = { Text("Endereço completo *") },
                                    singleLine = true,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .weight(0.58f)
                                        .testTag("checkout_address_input")
                                )
                            }
                        } else if (storeConfig.pickupAddress.isNotBlank()) {
                            Text(
                                text = "Retirada: ${storeConfig.pickupAddress}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Text(
                            text = "Forma de pagamento preferida",
                            style = MaterialTheme.typography.titleSmall
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PaymentMethod.entries.forEach { method ->
                                FilterChip(
                                    selected = paymentMethod == method,
                                    onClick = { paymentName = method.name },
                                    label = { Text(method.label) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                    ),
                                    modifier = Modifier.testTag("payment_${method.name.lowercase()}")
                                )
                            }
                        }

                        OutlinedTextField(
                            value = notes,
                            onValueChange = { notes = it },
                            label = { Text("Observações ou link STL/3MF") },
                            placeholder = { Text("Cor especial, personalização, prazo desejado...") },
                            minLines = 2,
                            maxLines = 4,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("checkout_notes_input")
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        // Totals
                        SummaryRow(label = "Subtotal", value = formatBrl(subtotal))
                        SummaryRow(
                            label = if (deliveryType == DeliveryType.ENTREGA) "Frete estimado" else "Retirada",
                            value = if (shippingFee > 0) formatBrl(shippingFee) else "Grátis"
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Total do pedido",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = formatBrl(total),
                                style = MaterialTheme.typography.headlineMedium.copy(
                                    fontFamily = JetBrainsMonoFontFamily
                                ),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        Button(
                            onClick = {
                                onSubmitOrder(
                                    customerName,
                                    customerPhone,
                                    customerEmail,
                                    deliveryType,
                                    address,
                                    cep,
                                    paymentMethod,
                                    notes
                                )
                            },
                            enabled = !isSubmitting,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp)
                                .testTag("submit_order_email_button")
                        ) {
                            if (isSubmitting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(22.dp),
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    strokeWidth = 2.5.dp
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Email,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Enviar pedido por e-mail",
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CartLineCard(
    item: CartItem,
    onIncrement: () -> Unit,
    onDecrement: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Image(
                painter = painterResource(id = resolveProductDrawable(item.imageKey)),
                contentDescription = item.productName,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(72.dp)
                    .clip(RoundedCornerShape(14.dp))
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = item.productName,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilamentColorDot(color = parseHexColor(item.colorHex), size = 12.dp)
                    Text(
                        text = "${item.colorName} · ${item.material}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = item.scaleLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = formatBrl(item.lineTotal),
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.Bold
                    ),
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                IconButton(onClick = onRemove) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Remover ${item.productName}",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onDecrement) {
                        Icon(
                            imageVector = Icons.Rounded.Remove,
                            contentDescription = "Diminuir quantidade",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Text(
                        text = "${item.quantity}",
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontFamily = JetBrainsMonoFontFamily
                        )
                    )
                    IconButton(onClick = onIncrement) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "Aumentar quantidade",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SummaryRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontFamily = JetBrainsMonoFontFamily
            ),
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
