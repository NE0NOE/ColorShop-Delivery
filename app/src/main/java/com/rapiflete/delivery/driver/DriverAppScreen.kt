package com.rapiflete.delivery.driver

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.SportsMotorsports
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rapiflete.delivery.model.GeoCoordinate
import com.rapiflete.delivery.model.OrderStatus
import com.rapiflete.delivery.model.SavedQuoteRecord
import com.rapiflete.delivery.model.calculateCourierCashCurrencySummary
import com.rapiflete.delivery.ui.screens.TokenLoginScreen
import com.rapiflete.delivery.ui.theme.ColorShopBackground
import com.rapiflete.delivery.ui.theme.ColorShopDeepPlum
import com.rapiflete.delivery.ui.theme.ColorShopMutedPlum
import com.rapiflete.delivery.ui.theme.ColorShopPrimary
import com.rapiflete.delivery.ui.theme.ColorShopSurface
import com.rapiflete.delivery.ui.theme.ColorShopSurfaceHigh
import com.rapiflete.delivery.ui.theme.ColorShopSurfaceLow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

@Composable
fun DriverAppScreen(viewModel: DriverViewModel) {
    val uiState by viewModel.uiState.collectAsState()

    val session = uiState.session
    if (session == null) {
        TokenLoginScreen(
            isDriverMode = true,
            isCloudConnected = uiState.isCloudConnected,
            isLoading = uiState.isLoading,
            errorMessage = uiState.errorMessage,
            onSubmitToken = viewModel::loginWithToken,
            onQuickLocalAdmin = null
        )
        return
    }

    val ordersForDate = remember(uiState.orders, uiState.selectedDateIso) {
        uiState.orders.filter { it.dateIso == uiState.selectedDateIso }
    }
    val inProgressCount = ordersForDate.count { it.orderStatus == OrderStatus.EN_RUTA }
    val deliveredCount = ordersForDate.count { it.orderStatus == OrderStatus.ENTREGADO }

    val displayedOrders = remember(ordersForDate, uiState.orderFilter) {
        when (uiState.orderFilter) {
            "EN_PROCESO" -> ordersForDate.filter { it.orderStatus == OrderStatus.EN_RUTA }
            "ENTREGADOS" -> ordersForDate.filter { it.orderStatus == OrderStatus.ENTREGADO }
            else -> ordersForDate
        }
    }

    var orderPendingDeliverConfirm by remember { mutableStateOf<SavedQuoteRecord?>(null) }

    if (orderPendingDeliverConfirm != null) {
        val target = orderPendingDeliverConfirm!!
        AlertDialog(
            onDismissRequest = { orderPendingDeliverConfirm = null },
            containerColor = Color.White,
            title = {
                Text(
                    text = "Confirmar entrega",
                    fontWeight = FontWeight.ExtraBold,
                    color = ColorShopDeepPlum
                )
            },
            text = {
                Text(
                    text = "¿Confirmas que entregaste el pedido ${target.receiptId} a ${target.customerNote}?",
                    fontSize = 13.sp,
                    color = ColorShopDeepPlum
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.markOrderDelivered(target.id)
                        orderPendingDeliverConfirm = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E7D32))
                ) {
                    Text("Sí, Entregado", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { orderPendingDeliverConfirm = null }) {
                    Text("Cancelar", color = ColorShopMutedPlum)
                }
            }
        )
    }

    Scaffold(
        containerColor = ColorShopSurface,
        bottomBar = {
            Surface(
                color = Color.White,
                shadowElevation = 8.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, ColorShopSurfaceHigh)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    DriverBottomTabButton(
                        icon = Icons.Filled.Inventory2,
                        label = "Mis Pedidos ($inProgressCount)",
                        selected = uiState.selectedTab == 0,
                        onClick = { viewModel.selectTab(0) },
                        modifier = Modifier.weight(1f)
                    )
                    DriverBottomTabButton(
                        icon = Icons.Filled.AccountBalanceWallet,
                        label = "Mi Cuadre",
                        selected = uiState.selectedTab == 1,
                        onClick = { viewModel.selectTab(1) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(ColorShopSurface)
                .padding(innerPadding)
        ) {
            // Header Motorizado
            Surface(
                color = Color.White,
                shadowElevation = 2.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(ColorShopSurfaceLow),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.SportsMotorsports,
                                    contentDescription = null,
                                    tint = ColorShopPrimary,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            Column {
                                Text(
                                    text = "🛵 ${session.displayName}",
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = ColorShopDeepPlum
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = if (uiState.isCloudConnected) Icons.Filled.CloudDone else Icons.Filled.CloudOff,
                                        contentDescription = null,
                                        tint = if (uiState.isCloudConnected) Color(0xFF2E7D32) else Color(0xFFE65100),
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = if (uiState.isCloudConnected) "Conectado en vivo" else "Modo local",
                                        fontSize = 11.sp,
                                        color = ColorShopMutedPlum
                                    )
                                }
                            }
                        }

                        IconButton(onClick = viewModel::logout) {
                            Icon(
                                imageVector = Icons.Filled.Logout,
                                contentDescription = "Salir",
                                tint = Color(0xFFD32F2F)
                            )
                        }
                    }

                    // Selector de fecha
                    val todayIso = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(ColorShopSurfaceLow)
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { viewModel.shiftDate(-1) }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Día anterior", tint = ColorShopPrimary)
                        }
                        Text(
                            text = if (uiState.selectedDateIso == todayIso) "Hoy · ${uiState.selectedDateIso}" else uiState.selectedDateIso,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = ColorShopDeepPlum,
                            modifier = Modifier.clickable { viewModel.resetToToday() }
                        )
                        IconButton(onClick = { viewModel.shiftDate(1) }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Día siguiente", tint = ColorShopPrimary)
                        }
                    }
                }
            }

            if (uiState.selectedTab == 0) {
                DriverOrdersTab(
                    orders = displayedOrders,
                    inProgressCount = inProgressCount,
                    deliveredCount = deliveredCount,
                    totalCount = ordersForDate.size,
                    activeFilter = uiState.orderFilter,
                    onSelectFilter = viewModel::selectFilter,
                    onRequestDeliver = { orderPendingDeliverConfirm = it },
                    onReopenRoute = { viewModel.markOrderInRoute(it.id) },
                    onSendComment = { order, msg -> viewModel.sendComment(order.id, msg) }
                )
            } else {
                DriverSettlementTab(
                    orders = ordersForDate,
                    currencySymbol = uiState.currencySymbol,
                    exchangeRate = uiState.exchangeRate
                )
            }
        }
    }
}

@Composable
private fun DriverBottomTabButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = if (selected) ColorShopPrimary else ColorShopSurfaceLow,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
            .height(44.dp)
            .clickable { onClick() }
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) Color.White else ColorShopDeepPlum,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = if (selected) Color.White else ColorShopDeepPlum
            )
        }
    }
}

@Composable
private fun DriverOrdersTab(
    orders: List<SavedQuoteRecord>,
    inProgressCount: Int,
    deliveredCount: Int,
    totalCount: Int,
    activeFilter: String,
    onSelectFilter: (String) -> Unit,
    onRequestDeliver: (SavedQuoteRecord) -> Unit,
    onReopenRoute: (SavedQuoteRecord) -> Unit,
    onSendComment: (SavedQuoteRecord, String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = activeFilter == "EN_PROCESO",
                onClick = { onSelectFilter("EN_PROCESO") },
                label = { Text("🛵 En Proceso ($inProgressCount)", fontSize = 12.sp, fontWeight = FontWeight.Bold) },
                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = ColorShopPrimary, selectedLabelColor = Color.White)
            )
            FilterChip(
                selected = activeFilter == "ENTREGADOS",
                onClick = { onSelectFilter("ENTREGADOS") },
                label = { Text("✅ Entregados ($deliveredCount)", fontSize = 12.sp, fontWeight = FontWeight.Bold) },
                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Color(0xFF2E7D32), selectedLabelColor = Color.White)
            )
            FilterChip(
                selected = activeFilter == "TODOS",
                onClick = { onSelectFilter("TODOS") },
                label = { Text("Todos ($totalCount)", fontSize = 12.sp, fontWeight = FontWeight.Bold) },
                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = ColorShopDeepPlum, selectedLabelColor = Color.White)
            )
        }

        if (orders.isEmpty()) {
            Surface(
                color = Color.White,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, ColorShopSurfaceHigh, RoundedCornerShape(18.dp))
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Sin pedidos en esta vista",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = ColorShopDeepPlum
                    )
                    Text(
                        text = "Cuando la tienda te asigne un envío aparecerá aquí automáticamente.",
                        fontSize = 12.sp,
                        color = ColorShopMutedPlum
                    )
                }
            }
        } else {
            orders.forEach { order ->
                DriverOrderCard(
                    order = order,
                    onRequestDeliver = { onRequestDeliver(order) },
                    onReopenRoute = { onReopenRoute(order) },
                    onSendComment = { msg -> onSendComment(order, msg) }
                )
            }
        }
    }
}

@Composable
private fun DriverOrderCard(
    order: SavedQuoteRecord,
    onRequestDeliver: () -> Unit,
    onReopenRoute: () -> Unit,
    onSendComment: (String) -> Unit
) {
    val context = LocalContext.current
    var commentDraft by remember(order.id) { mutableStateOf("") }
    var showComments by remember(order.id) { mutableStateOf(false) }

    val statusColor = when (order.orderStatus) {
        OrderStatus.EN_RUTA -> Color(0xFFE65100)
        OrderStatus.ENTREGADO -> Color(0xFF2E7D32)
        OrderStatus.CANCELADO -> Color(0xFFC62828)
    }

    Surface(
        color = Color.White,
        shape = RoundedCornerShape(20.dp),
        shadowElevation = 3.dp,
        border = BorderStroke(1.dp, ColorShopSurfaceHigh),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${order.receiptId} · ${order.timestamp}",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = ColorShopMutedPlum
                    )
                    Text(
                        text = order.customerNote,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = ColorShopDeepPlum
                    )
                    if (order.createdByName.isNotBlank()) {
                        Text(
                            text = "👤 Encargó: ${order.createdByName}",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = ColorShopPrimary
                        )
                    }
                }

                Surface(
                    color = statusColor.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(50)
                ) {
                    Text(
                        text = "${order.orderStatus.emoji} ${order.orderStatus.label}",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = statusColor,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            // Dirección y nota
            Surface(
                color = ColorShopBackground,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Filled.LocationOn, contentDescription = null, tint = ColorShopPrimary, modifier = Modifier.size(16.dp))
                        Text(
                            text = order.destinationLabel.ifBlank { "Ver punto en mapa" },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = ColorShopDeepPlum
                        )
                    }
                    if (order.approximateDeliveryTime.isNotBlank()) {
                        Text(
                            text = "🕒 Hora aprox: ${order.approximateDeliveryTime}",
                            fontSize = 11.sp,
                            color = ColorShopMutedPlum
                        )
                    }
                    if (order.orderComments.isNotBlank()) {
                        Text(
                            text = "📝 Nota tienda: ${order.orderComments}",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = ColorShopDeepPlum
                        )
                    }
                }
            }

            // Acciones rápidas: Maps, Llamar, WhatsApp
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        val coord = GeoCoordinate(order.destinationLat, order.destinationLng)
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(coord.toGeoUri(order.customerNote)))
                        runCatching { context.startActivity(intent) }.onFailure {
                            val fallback = Intent(Intent.ACTION_VIEW, Uri.parse(coord.toStaticGoogleMapsUrl()))
                            runCatching { context.startActivity(fallback) }
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Filled.Map, contentDescription = null, modifier = Modifier.size(15.dp), tint = ColorShopPrimary)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Maps", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = ColorShopPrimary)
                }

                if (order.customerPhone.isNotBlank()) {
                    OutlinedButton(
                        onClick = {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${order.customerPhone}")))
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Filled.Call, contentDescription = null, modifier = Modifier.size(15.dp), tint = Color(0xFF2E7D32))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Llamar", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFF2E7D32))
                    }

                    OutlinedButton(
                        onClick = {
                            val digits = order.customerPhone.filter { it.isDigit() }
                            val full = if (digits.startsWith("505")) digits else "505$digits"
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://api.whatsapp.com/send?phone=$full")))
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = null, modifier = Modifier.size(15.dp), tint = Color(0xFF128C7E))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("WA", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFF128C7E))
                    }
                }
            }

            // Bloque financiero del pedido para el motorizado
            val cur = order.currencySymbol
            Surface(
                color = ColorShopSurfaceLow.copy(alpha = 0.7f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Total pedido:", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = ColorShopDeepPlum)
                        Text(
                            text = "$cur ${String.format(Locale.US, "%.2f", order.totalAmount)}",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = ColorShopDeepPlum
                        )
                    }
                    Text(
                        text = "💳 ${order.paymentDetail}",
                        fontSize = 11.sp,
                        color = ColorShopMutedPlum
                    )
                    HorizontalDivider(color = ColorShopSurfaceHigh)
                    Text(
                        text = "• Cobras en efectivo: $cur ${String.format(Locale.US, "%.2f", order.effectiveCashToCollect)}",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = ColorShopDeepPlum
                    )
                    Text(
                        text = "• Tu tarifa (envío): $cur ${String.format(Locale.US, "%.2f", order.deliveryFee)}" +
                            if (order.driverCashRetained > 0.009) " (retienes $cur ${String.format(Locale.US, "%.2f", order.driverCashRetained)})" else "",
                        fontSize = 11.sp,
                        color = Color(0xFF2E7D32),
                        fontWeight = FontWeight.Bold
                    )
                    if (order.storeCashOwedByDriver > 0.009) {
                        Text(
                            text = "• Entregas a ColorShop: $cur ${String.format(Locale.US, "%.2f", order.storeCashOwedByDriver)}",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = ColorShopPrimary
                        )
                    }
                    if (order.driverPendingFromStore > 0.009) {
                        Text(
                            text = "• ColorShop te debe: $cur ${String.format(Locale.US, "%.2f", order.driverPendingFromStore)} (${if (order.isDriverPaid) "✅ Pagado" else "⏳ Pendiente"})",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (order.isDriverPaid) Color(0xFF2E7D32) else Color(0xFFE65100)
                        )
                    }
                }
            }

            // Botón principal de estado
            if (order.orderStatus == OrderStatus.EN_RUTA) {
                Button(
                    onClick = onRequestDeliver,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E7D32)),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                ) {
                    Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Marcar como Entregado", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            } else if (order.orderStatus == OrderStatus.ENTREGADO) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "✅ Entregado ${order.deliveredAt.ifBlank { "" }}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF2E7D32)
                    )
                    TextButton(onClick = onReopenRoute) {
                        Text("Volver a En Ruta", fontSize = 11.sp, color = ColorShopMutedPlum)
                    }
                }
            }

            // Comentarios / Incidencias hacia la tienda
            Surface(
                color = ColorShopBackground,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showComments = !showComments }
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "💬 Comentarios con Tienda (${order.driverComments.size}) — tocar para abrir",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = ColorShopPrimary
                    )

                    if (showComments) {
                        order.driverComments.forEach { c ->
                            Surface(
                                color = Color.White,
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(8.dp)) {
                                    Text(
                                        text = "${c.authorName} (${c.authorRole}) · ${c.timestamp}",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = ColorShopPrimary
                                    )
                                    Text(text = c.message, fontSize = 12.sp, color = ColorShopDeepPlum)
                                }
                            }
                        }

                        val quickPresets = listOf("En camino", "Cliente no contesta", "Pagará por transferencia")
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            quickPresets.forEach { preset ->
                                Surface(
                                    color = ColorShopSurfaceHigh,
                                    shape = RoundedCornerShape(50),
                                    modifier = Modifier.clickable {
                                        onSendComment(preset)
                                        Toast.makeText(context, "Comentario enviado", Toast.LENGTH_SHORT).show()
                                    }
                                ) {
                                    Text(
                                        text = preset,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = ColorShopPrimary,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = commentDraft,
                                onValueChange = { commentDraft = it },
                                placeholder = { Text("Escribir nota a la tienda...", fontSize = 11.sp) },
                                singleLine = true,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = ColorShopPrimary,
                                    unfocusedBorderColor = ColorShopSurfaceHigh,
                                    focusedContainerColor = Color.White,
                                    unfocusedContainerColor = Color.White
                                ),
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = {
                                    if (commentDraft.isNotBlank()) {
                                        onSendComment(commentDraft)
                                        commentDraft = ""
                                    }
                                },
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(ColorShopPrimary)
                            ) {
                                Icon(Icons.Filled.Send, contentDescription = "Enviar", tint = Color.White, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DriverSettlementTab(
    orders: List<SavedQuoteRecord>,
    currencySymbol: String,
    exchangeRate: Double
) {
    val activeOrders = orders.filter { it.orderStatus != OrderStatus.CANCELADO }
    val deliveredCount = activeOrders.count { it.orderStatus == OrderStatus.ENTREGADO }
    val inRouteCount = activeOrders.count { it.orderStatus == OrderStatus.EN_RUTA }

    val cashSummary = calculateCourierCashCurrencySummary(activeOrders, exchangeRate)
    val totalDeliveryEarned = activeOrders.sumOf { it.deliveryFee }
    val totalPendingFromStore = activeOrders.sumOf { it.driverPendingFromStore }
    val totalUnpaidFromStore = activeOrders.filter { !it.isDriverPaid }.sumOf { it.driverPendingFromStore }
    val totalPaidFromStore = (totalPendingFromStore - totalUnpaidFromStore).coerceAtLeast(0.0)

    val netBalanceWithStore = cashSummary.totalStoreCashOwedByDriver - totalUnpaidFromStore

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Resumen de actividad
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SettlementMiniStat("Asignados", "${activeOrders.size}", ColorShopPrimary, Modifier.weight(1f))
            SettlementMiniStat("En Proceso", "$inRouteCount", Color(0xFFE65100), Modifier.weight(1f))
            SettlementMiniStat("Entregados", "$deliveredCount", Color(0xFF2E7D32), Modifier.weight(1f))
        }

        // Balance Neto Final del Día
        Surface(
            color = when {
                netBalanceWithStore > 0.5 -> ColorShopPrimary
                netBalanceWithStore < -0.5 -> Color(0xFFE65100)
                else -> Color(0xFF2E7D32)
            },
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "BALANCE FINAL CON COLORSHOP",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White.copy(alpha = 0.85f)
                )
                Text(
                    text = when {
                        netBalanceWithStore > 0.5 -> "Entregas a la tienda: $currencySymbol ${String.format(Locale.US, "%.2f", netBalanceWithStore)}"
                        netBalanceWithStore < -0.5 -> "La tienda te debe: $currencySymbol ${String.format(Locale.US, "%.2f", abs(netBalanceWithStore))}"
                        else -> "✅ Cuentas saldadas ($currencySymbol 0.00)"
                    },
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White
                )
                Text(
                    text = "Ganancia total de envíos hoy: $currencySymbol ${String.format(Locale.US, "%.2f", totalDeliveryEarned)}",
                    fontSize = 12.sp,
                    color = Color.White.copy(alpha = 0.9f)
                )
            }
        }

        // 3 tarjetas desglosadas
        SettlementDetailCard(
            title = "🏪 Efectivo que es de la Tienda",
            amountText = "$currencySymbol ${String.format(Locale.US, "%.2f", cashSummary.totalStoreCashOwedByDriver)}",
            subtitle = buildString {
                append("En mano: C$ ${String.format(Locale.US, "%.2f", cashSummary.totalNioInHand)}")
                if (cashSummary.totalUsdInHand > 0.009) {
                    append(" + $ ${String.format(Locale.US, "%.2f", cashSummary.totalUsdInHand)}")
                }
                if (cashSummary.totalStoreChangeAdvance > 0.009) {
                    append("\nIncluye cambio adelantado por tienda: $currencySymbol ${String.format(Locale.US, "%.2f", cashSummary.totalStoreChangeAdvance)}")
                }
            },
            accentColor = ColorShopPrimary
        )

        SettlementDetailCard(
            title = "🛵 Para mí (Retenido en Efectivo)",
            amountText = "$currencySymbol ${String.format(Locale.US, "%.2f", cashSummary.totalDriverCashRetained)}",
            subtitle = "Tarifas de envío descontadas directamente del efectivo cobrado.",
            accentColor = Color(0xFF2E7D32)
        )

        SettlementDetailCard(
            title = "💳 La Tienda me debe (Transf. / POS)",
            amountText = "$currencySymbol ${String.format(Locale.US, "%.2f", totalUnpaidFromStore)}",
            subtitle = "Pendiente de liquidar: $currencySymbol ${String.format(Locale.US, "%.2f", totalUnpaidFromStore)} · Ya pagado: $currencySymbol ${String.format(Locale.US, "%.2f", totalPaidFromStore)}",
            accentColor = Color(0xFFE65100)
        )

        // Detalle por pedido
        Text(
            text = "Detalle por Pedido (${activeOrders.size})",
            fontSize = 14.sp,
            fontWeight = FontWeight.ExtraBold,
            color = ColorShopDeepPlum
        )

        activeOrders.forEach { rec ->
            Surface(
                color = Color.White,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, ColorShopSurfaceHigh),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${rec.receiptId} · ${rec.customerNote}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = ColorShopDeepPlum
                        )
                        Text(
                            text = "${rec.orderStatus.emoji} ${rec.orderStatus.label} · Envío: $currencySymbol ${rec.deliveryFee.toInt()}",
                            fontSize = 11.sp,
                            color = ColorShopMutedPlum
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        if (rec.storeCashOwedByDriver > 0.009) {
                            Text(
                                text = "Tienda: $currencySymbol ${rec.storeCashOwedByDriver.toInt()}",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = ColorShopPrimary
                            )
                        }
                        if (rec.driverPendingFromStore > 0.009) {
                            Text(
                                text = if (rec.isDriverPaid) "✅ Pagado" else "Te deben: $currencySymbol ${rec.driverPendingFromStore.toInt()}",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (rec.isDriverPaid) Color(0xFF2E7D32) else Color(0xFFE65100)
                            )
                        } else {
                            Text(
                                text = "Retenido",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFF2E7D32)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettlementMiniStat(
    label: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = Color.White,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, ColorShopSurfaceHigh),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(text = value, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = color)
            Text(text = label, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = ColorShopMutedPlum)
        }
    }
}

@Composable
private fun SettlementDetailCard(
    title: String,
    amountText: String,
    subtitle: String,
    accentColor: Color
) {
    Surface(
        color = Color.White,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.28f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(text = title, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = ColorShopDeepPlum)
                Icon(Icons.Filled.Payments, contentDescription = null, tint = accentColor, modifier = Modifier.size(18.dp))
            }
            Text(text = amountText, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = accentColor)
            Text(text = subtitle, fontSize = 11.sp, color = ColorShopMutedPlum)
        }
    }
}
