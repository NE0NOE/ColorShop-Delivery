package com.rapiflete.delivery.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rapiflete.delivery.model.ChangeProvider
import com.rapiflete.delivery.model.LineCurrency
import com.rapiflete.delivery.model.PaymentLine
import com.rapiflete.delivery.model.PaymentLineMethod
import com.rapiflete.delivery.model.PaymentLinesSummary
import com.rapiflete.delivery.model.TransferBankType
import com.rapiflete.delivery.ui.theme.ColorShopBackground
import com.rapiflete.delivery.ui.theme.ColorShopDeepPlum
import com.rapiflete.delivery.ui.theme.ColorShopMutedPlum
import com.rapiflete.delivery.ui.theme.ColorShopPrimary
import com.rapiflete.delivery.ui.theme.ColorShopSurfaceHigh
import com.rapiflete.delivery.ui.theme.ColorShopSurfaceLow
import java.util.Locale

@Composable
fun PaymentBlocksEditor(
    lines: List<PaymentLine>,
    summary: PaymentLinesSummary,
    baseCurrencySymbol: String,
    exchangeRate: Double,
    onAddLine: (Boolean) -> Unit,
    onUpdateLine: (PaymentLine) -> Unit,
    onRemoveLine: (String) -> Unit,
    onExitBlocksMode: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Pagos por Bloques (Permutaciones)",
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold,
                color = ColorShopDeepPlum
            )
            TextButton(onClick = onExitBlocksMode) {
                Text(
                    text = "Volver a modo simple",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = ColorShopPrimary
                )
            }
        }

        lines.forEachIndexed { index, line ->
            PaymentBlockCard(
                index = index + 1,
                line = line,
                canDelete = lines.size > 1,
                baseCurrencySymbol = baseCurrencySymbol,
                exchangeRate = exchangeRate,
                onUpdate = onUpdateLine,
                onDelete = { onRemoveLine(line.id) }
            )
        }

        // Barra de estado y botón rápido para completar restante
        Surface(
            color = if (summary.isBalanced) Color(0xFFE8F5E9) else ColorShopSurfaceLow,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(
                    1.dp,
                    if (summary.isBalanced) Color(0xFF4CAF50).copy(alpha = 0.45f) else ColorShopPrimary.copy(alpha = 0.35f),
                    RoundedCornerShape(12.dp)
                )
        ) {
            Column(
                modifier = Modifier.padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = when {
                            summary.isBalanced -> "✅ Total cubierto (100%)"
                            summary.remainingBase > 0.5 -> "⏳ Restante: $baseCurrencySymbol ${String.format(Locale.US, "%.2f", summary.remainingBase)} (≈$${String.format(Locale.US, "%.2f", summary.remainingUsd)})"
                            else -> "⚠️ Excedente: $baseCurrencySymbol ${String.format(Locale.US, "%.2f", summary.overpaidBase)}"
                        },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (summary.isBalanced) Color(0xFF1B5E20) else ColorShopDeepPlum
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (summary.remainingBase > 0.5) {
                        OutlinedButton(
                            onClick = { onAddLine(true) },
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = ColorShopPrimary),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Completar restante", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    } else {
                        OutlinedButton(
                            onClick = { onAddLine(false) },
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = ColorShopPrimary),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Agregar otro bloque", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PaymentBlockCard(
    index: Int,
    line: PaymentLine,
    canDelete: Boolean,
    baseCurrencySymbol: String,
    exchangeRate: Double,
    onUpdate: (PaymentLine) -> Unit,
    onDelete: () -> Unit
) {
    var amountText by remember(line.id, line.amountInLineCurrency) {
        mutableStateOf(
            if (line.amountInLineCurrency <= 0.0) ""
            else if (kotlin.math.abs(line.amountInLineCurrency - line.amountInLineCurrency.toInt()) < 0.01) {
                line.amountInLineCurrency.toInt().toString()
            } else {
                String.format(Locale.US, "%.2f", line.amountInLineCurrency)
            }
        )
    }
    var tenderedText by remember(line.id, line.cashTenderedInLineCurrency) {
        mutableStateOf(
            if (line.cashTenderedInLineCurrency <= 0.0) ""
            else if (kotlin.math.abs(line.cashTenderedInLineCurrency - line.cashTenderedInLineCurrency.toInt()) < 0.01) {
                line.cashTenderedInLineCurrency.toInt().toString()
            } else {
                String.format(Locale.US, "%.2f", line.cashTenderedInLineCurrency)
            }
        )
    }

    Surface(
        color = ColorShopBackground,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, ColorShopSurfaceHigh, RoundedCornerShape(12.dp))
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Pago #$index · ${line.method.emoji} ${line.method.label}",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = ColorShopPrimary
                )
                if (canDelete) {
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.size(24.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Quitar bloque",
                            tint = ColorShopMutedPlum,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            // Método del bloque
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                PaymentLineMethod.entries.forEach { method ->
                    FilterChip(
                        selected = line.method == method,
                        onClick = { onUpdate(line.copy(method = method)) },
                        label = { Text("${method.emoji} ${method.label}", fontSize = 10.sp, fontWeight = FontWeight.Bold) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = ColorShopPrimary,
                            selectedLabelColor = Color.White
                        )
                    )
                }
            }

            // Moneda + Monto
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    LineCurrency.entries.forEach { curOpt ->
                        FilterChip(
                            selected = line.currency == curOpt,
                            onClick = { onUpdate(line.copy(currency = curOpt)) },
                            label = { Text(curOpt.symbol, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = ColorShopDeepPlum,
                                selectedLabelColor = Color.White
                            )
                        )
                    }
                }

                OutlinedTextField(
                    value = amountText,
                    onValueChange = { raw ->
                        amountText = raw
                        val parsed = raw.replace(",", ".").trim().toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
                        onUpdate(line.copy(amountInLineCurrency = parsed))
                    },
                    label = { Text("Monto (${line.currency.symbol})", fontSize = 10.sp) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ColorShopPrimary,
                        unfocusedBorderColor = ColorShopSurfaceHigh,
                        focusedContainerColor = Color.White,
                        unfocusedContainerColor = Color.White
                    ),
                    modifier = Modifier.weight(1f)
                )
            }

            if ((baseCurrencySymbol.trim() != "$" && line.currency == LineCurrency.USD) ||
                (baseCurrencySymbol.trim() == "$" && line.currency == LineCurrency.NIO)
            ) {
                val eq = line.amountInBase(baseCurrencySymbol, exchangeRate)
                Text(
                    text = "Equivale a $baseCurrencySymbol ${String.format(Locale.US, "%.2f", eq)} (TC: ${String.format(Locale.US, "%.2f", exchangeRate)})",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = ColorShopMutedPlum
                )
            }

            if (line.method == PaymentLineMethod.TRANSFER) {
                HorizontalDivider(color = ColorShopSurfaceHigh.copy(alpha = 0.6f))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    TransferBankType.entries.forEach { bank ->
                        FilterChip(
                            selected = line.bank == bank,
                            onClick = { onUpdate(line.copy(bank = bank)) },
                            label = { Text("🏦 ${bank.displayName}", fontSize = 10.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = ColorShopPrimary,
                                selectedLabelColor = Color.White
                            )
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = !line.isPendingOnDelivery,
                        onClick = { onUpdate(line.copy(isPendingOnDelivery = false)) },
                        label = { Text("✅ Acreditada", fontSize = 10.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = Color(0xFF2E7D32),
                            selectedLabelColor = Color.White
                        )
                    )
                    FilterChip(
                        selected = line.isPendingOnDelivery,
                        onClick = { onUpdate(line.copy(isPendingOnDelivery = true)) },
                        label = { Text("⏳ Al recibir", fontSize = 10.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = Color(0xFFE65100),
                            selectedLabelColor = Color.White
                        )
                    )
                }
            }

            if (line.method == PaymentLineMethod.POS) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = line.isPendingOnDelivery,
                        onClick = { onUpdate(line.copy(isPendingOnDelivery = true)) },
                        label = { Text("💳 Cobrar POS al entregar", fontSize = 10.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = Color(0xFFE65100),
                            selectedLabelColor = Color.White
                        )
                    )
                    FilterChip(
                        selected = !line.isPendingOnDelivery,
                        onClick = { onUpdate(line.copy(isPendingOnDelivery = false)) },
                        label = { Text("✅ Ya cobrado", fontSize = 10.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = Color(0xFF2E7D32),
                            selectedLabelColor = Color.White
                        )
                    )
                }
            }

            if (line.method == PaymentLineMethod.CASH) {
                OutlinedTextField(
                    value = tenderedText,
                    onValueChange = { raw ->
                        tenderedText = raw
                        val parsed = raw.replace(",", ".").trim().toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
                        onUpdate(line.copy(cashTenderedInLineCurrency = parsed))
                    },
                    label = { Text("Paga con billete de (${line.currency.symbol}) — opcional para vuelto", fontSize = 10.sp) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ColorShopPrimary,
                        unfocusedBorderColor = ColorShopSurfaceHigh,
                        focusedContainerColor = Color.White,
                        unfocusedContainerColor = Color.White
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                if (line.cashTenderedInLineCurrency > line.amountInLineCurrency + 0.009) {
                    val chgBase = (line.tenderedInBase(baseCurrencySymbol, exchangeRate) - line.amountInBase(baseCurrencySymbol, exchangeRate)).coerceAtLeast(0.0)
                    Text(
                        text = "Vuelto: $baseCurrencySymbol ${String.format(Locale.US, "%.2f", chgBase)}",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFE65100)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = line.changeProvider != ChangeProvider.DRIVER,
                            onClick = { onUpdate(line.copy(changeProvider = ChangeProvider.STORE)) },
                            label = { Text("🏪 Vuelto de Tienda", fontSize = 10.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = ColorShopPrimary,
                                selectedLabelColor = Color.White
                            )
                        )
                        FilterChip(
                            selected = line.changeProvider == ChangeProvider.DRIVER,
                            onClick = { onUpdate(line.copy(changeProvider = ChangeProvider.DRIVER)) },
                            label = { Text("🛵 Vuelto Motorizado", fontSize = 10.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = Color(0xFF2E7D32),
                                selectedLabelColor = Color.White
                            )
                        )
                    }
                }
            }
        }
    }
}
