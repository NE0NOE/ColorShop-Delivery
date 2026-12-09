package com.rapiflete.delivery.model

import java.util.Locale

data class GeoCoordinate(
    val latitude: Double,
    val longitude: Double
) {
    fun format(decimals: Int = 6): String {
        return String.format(Locale.US, "%.${decimals}f, %.${decimals}f", latitude, longitude)
    }

    fun toStaticGoogleMapsUrl(): String {
        return String.format(Locale.US, "https://maps.google.com/?q=%.6f,%.6f", latitude, longitude)
    }

    fun toGeoUri(label: String = "Punto de entrega"): String {
        val encodedLabel = java.net.URLEncoder.encode(label, "UTF-8")
        return String.format(
            Locale.US,
            "geo:%.6f,%.6f?q=%.6f,%.6f(%s)",
            latitude,
            longitude,
            latitude,
            longitude,
            encodedLabel
        )
    }
}

enum class DistanceCalculationMode(val displayName: String, val shortLabel: String) {
    OSRM_DRIVING("Ruta real por calles (OSRM)", "Ruta Calles"),
    STRAIGHT_LINE_ADJUSTED("Línea recta + factor de ajuste", "Línea Recta")
}

enum class RoundingMode(val displayName: String, val step: Int) {
    NONE("Exacto (sin redondeo decimal)", 1),
    MULTIPLE_5("Redondear a múltiplos de 5", 5),
    MULTIPLE_10("Redondear a múltiplos de 10", 10)
}

enum class SurchargeType(val displayName: String) {
    FIXED("Fijo"),
    PERCENTAGE("Porcentaje (%)")
}

enum class LocationSourceType(val badgeText: String) {
    WHATSAPP_SHARE("Compartido desde WhatsApp / Maps"),
    SHORT_LINK("Enlace de Google Maps resuelto"),
    PLUS_CODE("Plus Code (Código Abierto)"),
    COORDINATES("Coordenadas directas"),
    ADDRESS_SEARCH("Búsqueda de dirección"),
    MAP_TAP("Pin seleccionado en mapa")
}

enum class CourierStatus(val label: String) {
    AVAILABLE("Disponibles"),
    ON_ROUTE("En Ruta"),
    OFF_DUTY("Fuera de Turno")
}

enum class OrderStatus(val label: String, val emoji: String) {
    EN_RUTA("En Ruta", "🛵"),
    ENTREGADO("Entregado", "✅"),
    CANCELADO("Cancelado", "❌")
}

enum class ShareOutputFormat(val label: String, val shortLabel: String) {
    WHATSAPP_TEXT("Texto para WhatsApp", "Texto"),
    IMAGE_RECEIPT("Imagen de Recibo Digital", "Imagen")
}

enum class PaymentMethodType(val label: String, val badgeLabel: String) {
    CASH("Efectivo", "Cobro Efectivo"),
    TRANSFER("Transferencia", "Transferencia Bancaria"),
    POS("POS / Tarjeta", "Pagar por POS"),
    MIXED("Mixto / Parcial", "Pago Mixto")
}

enum class CashPaymentCurrency(val symbol: String, val code: String, val displayName: String) {
    NIO("C$", "NIO", "Córdobas (C$)"),
    USD("$", "USD", "Dólares ($)"),
    MIXED_NIO_USD("C$+$", "MIXED", "Mixto (C$ + $)")
}

enum class ChangeProvider(val label: String, val shortLabel: String) {
    NONE("Sin cambio / Pago exacto", "Exacto"),
    STORE("Tienda entrega cambio al motorizado", "Cambio de Tienda"),
    DRIVER("Motorizado pone el cambio", "Cambio Motorizado")
}

private fun roundToCents(value: Double): Double = kotlin.math.round(value * 100.0) / 100.0

data class CashChangeDetails(
    val cashToCollectInBase: Double,
    val paidAmount: Double,
    val paidCurrency: CashPaymentCurrency,
    val baseCurrency: CashPaymentCurrency,
    val exchangeRate: Double,
    val equivalentPaidInBase: Double,
    val changeDueInBase: Double,
    val shortfallInBase: Double,
    val effectiveChangeProvider: ChangeProvider,
    val storeChangeAdvanceInBase: Double,
    val paidNioAmount: Double = 0.0,
    val paidUsdAmount: Double = 0.0
) {
    val hasCashPaymentSpecified: Boolean
        get() = paidAmount > 0.009 || paidNioAmount > 0.009 || paidUsdAmount > 0.009
    val isMixedCurrencyPayment: Boolean
        get() = paidCurrency == CashPaymentCurrency.MIXED_NIO_USD && paidNioAmount > 0.009 && paidUsdAmount > 0.009
    val isForeignCurrencyPayment: Boolean
        get() = when (paidCurrency) {
            CashPaymentCurrency.MIXED_NIO_USD ->
                (baseCurrency == CashPaymentCurrency.NIO && paidUsdAmount > 0.009) ||
                    (baseCurrency == CashPaymentCurrency.USD && paidNioAmount > 0.009)
            else -> paidCurrency != baseCurrency
        }
    val isInsufficient: Boolean get() = hasCashPaymentSpecified && shortfallInBase > 0.009
    val hasChangeDue: Boolean get() = hasCashPaymentSpecified && changeDueInBase > 0.009
    val isExactPayment: Boolean get() = hasCashPaymentSpecified && !isInsufficient && !hasChangeDue
}

fun calculateCashChange(
    cashToCollectInBase: Double,
    paidAmount: Double,
    paidCurrency: CashPaymentCurrency,
    baseCurrencySymbol: String = "C$",
    exchangeRate: Double = 36.60,
    requestedChangeProvider: ChangeProvider = ChangeProvider.STORE,
    paidNioAmount: Double = 0.0,
    paidUsdAmount: Double = 0.0
): CashChangeDetails {
    val baseCurrency = if (baseCurrencySymbol.trim() == "$") CashPaymentCurrency.USD else CashPaymentCurrency.NIO
    val safeRate = if (exchangeRate > 0.0) exchangeRate else 36.60
    val safeCollect = roundToCents(cashToCollectInBase.coerceAtLeast(0.0))

    val effectiveNio: Double
    val effectiveUsd: Double
    val effectivePaidScalar: Double
    val equivBase: Double

    when (paidCurrency) {
        CashPaymentCurrency.MIXED_NIO_USD -> {
            effectiveNio = roundToCents(paidNioAmount.coerceAtLeast(0.0))
            effectiveUsd = roundToCents(paidUsdAmount.coerceAtLeast(0.0))
            equivBase = roundToCents(
                if (baseCurrency == CashPaymentCurrency.NIO) {
                    effectiveNio + effectiveUsd * safeRate
                } else {
                    effectiveUsd + effectiveNio / safeRate
                }
            )
            effectivePaidScalar = equivBase
        }
        CashPaymentCurrency.NIO -> {
            effectiveNio = roundToCents((if (paidAmount > 0.009) paidAmount else paidNioAmount).coerceAtLeast(0.0))
            effectiveUsd = 0.0
            effectivePaidScalar = effectiveNio
            equivBase = if (baseCurrency == CashPaymentCurrency.NIO) effectiveNio else roundToCents(effectiveNio / safeRate)
        }
        CashPaymentCurrency.USD -> {
            effectiveNio = 0.0
            effectiveUsd = roundToCents((if (paidAmount > 0.009) paidAmount else paidUsdAmount).coerceAtLeast(0.0))
            effectivePaidScalar = effectiveUsd
            equivBase = if (baseCurrency == CashPaymentCurrency.USD) effectiveUsd else roundToCents(effectiveUsd * safeRate)
        }
    }

    if (effectivePaidScalar <= 0.009) {
        return CashChangeDetails(
            cashToCollectInBase = safeCollect,
            paidAmount = 0.0,
            paidCurrency = paidCurrency,
            baseCurrency = baseCurrency,
            exchangeRate = safeRate,
            equivalentPaidInBase = 0.0,
            changeDueInBase = 0.0,
            shortfallInBase = 0.0,
            effectiveChangeProvider = ChangeProvider.NONE,
            storeChangeAdvanceInBase = 0.0,
            paidNioAmount = 0.0,
            paidUsdAmount = 0.0
        )
    }

    val diff = roundToCents(equivBase - safeCollect)
    val changeDue = if (diff > 0.009) diff else 0.0
    val shortfall = if (diff < -0.009) -diff else 0.0
    val effectiveProvider = if (changeDue > 0.009) {
        if (requestedChangeProvider == ChangeProvider.NONE) ChangeProvider.STORE else requestedChangeProvider
    } else {
        ChangeProvider.NONE
    }
    val storeAdvance = if (effectiveProvider == ChangeProvider.STORE) changeDue else 0.0

    return CashChangeDetails(
        cashToCollectInBase = safeCollect,
        paidAmount = effectivePaidScalar,
        paidCurrency = paidCurrency,
        baseCurrency = baseCurrency,
        exchangeRate = safeRate,
        equivalentPaidInBase = equivBase,
        changeDueInBase = changeDue,
        shortfallInBase = shortfall,
        effectiveChangeProvider = effectiveProvider,
        storeChangeAdvanceInBase = storeAdvance,
        paidNioAmount = effectiveNio,
        paidUsdAmount = effectiveUsd
    )
}

data class MixedPaymentSettlement(
    val grandTotal: Double,
    val deliveryFee: Double,
    val productAmount: Double,
    val transferAmount: Double,
    val cashToCollect: Double,
    val driverRetainedFromCash: Double,
    val storeOwedByDriver: Double,
    val driverPendingFromStore: Double
) {
    val isDriverFullyPaidByCash: Boolean
        get() = driverPendingFromStore <= 0.009
}

fun calculateMixedPaymentSettlement(
    productAmount: Double,
    deliveryFee: Double,
    partialTransferAmount: Double,
    storeChangeAdvance: Double = 0.0
): MixedPaymentSettlement {
    val safeProduct = productAmount.coerceAtLeast(0.0)
    val safeFee = deliveryFee.coerceAtLeast(0.0)
    val grandTotal = roundToCents((safeProduct + safeFee).coerceAtLeast(0.0))
    val effectiveTransfer = roundToCents(partialTransferAmount.coerceIn(0.0, grandTotal))
    val cashToCollect = roundToCents((grandTotal - effectiveTransfer).coerceAtLeast(0.0))
    val totalCashAvailableToDriver = roundToCents(cashToCollect + storeChangeAdvance.coerceAtLeast(0.0))
    val driverRetained = roundToCents(minOf(totalCashAvailableToDriver, safeFee))
    val storeOwedByDriver = roundToCents((totalCashAvailableToDriver - driverRetained).coerceAtLeast(0.0))
    val driverPendingFromStore = roundToCents((safeFee - driverRetained).coerceAtLeast(0.0))
    return MixedPaymentSettlement(
        grandTotal = grandTotal,
        deliveryFee = safeFee,
        productAmount = safeProduct,
        transferAmount = effectiveTransfer,
        cashToCollect = cashToCollect,
        driverRetainedFromCash = driverRetained,
        storeOwedByDriver = storeOwedByDriver,
        driverPendingFromStore = driverPendingFromStore
    )
}

enum class TransferBankType(val displayName: String) {
    BAC("BAC"),
    LAFISE("Lafise"),
    BANPRO("Banpro"),
    FICOHSA("Ficohsa")
}

data class CourierDriver(
    val id: String,
    val name: String,
    val initials: String,
    val badgeTag: String = "Tienda",
    val vehicleType: String = "Motocicleta",
    val vehicleModel: String = "Suzuki GN 125",
    val plate: String,
    val phone: String,
    val documentId: String = "",
    val shift: String = "Mañana (8a-4p)",
    val rating: Double = 4.9,
    val status: CourierStatus = CourierStatus.AVAILABLE,
    val statusDetail: String = "Disponible en tienda matriz",
    val includeNameInCustomerMessage: Boolean = true,
    val includePhoneInCustomerMessage: Boolean = true
)

data class SpecialZoneRule(
    val id: String,
    val name: String,
    val iconEmoji: String = "📍",
    val basePrice: Double,
    val centerLat: Double = 12.1560,
    val centerLng: Double = -86.3520,
    val radiusKm: Double = 2.5,
    val appliesExtraKm: Boolean = true,
    val extraKmPrice: Double = 10.0
)

data class CustomSurchargeRule(
    val id: String,
    val name: String,
    val type: SurchargeType = SurchargeType.FIXED,
    val value: Double = 15.0
)

data class CatalogProductPreset(
    val id: String,
    val name: String,
    val price: Double
)

fun defaultCatalogProducts(): List<CatalogProductPreset> = listOf(
    CatalogProductPreset("p_lentes_400", "Lentes", 400.0),
    CatalogProductPreset("p_lentes_500", "Lentes", 500.0),
    CatalogProductPreset("p_solucion", "Solución", 320.0),
    CatalogProductPreset("p_kit_700", "Kit", 700.0),
    CatalogProductPreset("p_kit_800", "Kit", 800.0),
    CatalogProductPreset("p_lagrimas", "Lágrimas", 150.0),
    CatalogProductPreset("p_estuche", "Estuche viaje", 120.0)
)

data class FrozenDestination(
    val coordinate: GeoCoordinate,
    val label: String,
    val sourceRawText: String,
    val capturedAtTime: String,
    val isFrozen: Boolean = true,
    val sourceType: LocationSourceType = LocationSourceType.WHATSAPP_SHARE,
    val detectedZoneMunicipality: String? = null
)

const val DEFAULT_CUSTOMER_MESSAGE_TEMPLATE = """🛵 *COTIZACIÓN DE ENVÍO - {nombre_tienda}*
👤 *Recibe / Cliente:* {cliente}
📞 *Teléfono:* {telefono_cliente}
📍 *Destino:* {direccion}
🗺️ *Ubicación en mapa:* {ubicacion_maps}
📏 *Distancia:* {distancia}
🕒 *Hora aprox. de entrega:* {hora_entrega}
📝 *Comentarios del pedido:* {comentarios}
🛵 *Motorizado asignado:* {repartidor}
📱 *Contacto motorizado:* {telefono_repartidor}
💳 *Método de pago:* {metodo_pago}
🏦 *Banco:* {banco}
────────────────────
🛍️ *Total Productos / Mercadería:* {mercaderia}
{tarifa_envio}
────────────────────
💰 *{total}*
💵 *Pago y cambio:* {cambio_cliente}
⏰ *Horarios de atención:* {horarios_atencion}"""

const val DEFAULT_DRIVER_DISPATCH_TEMPLATE = """📦 *DESPACHO DE ENVÍO - COLORSHOP DELIVERY*
👤 *Recibe / Cliente:* {cliente}
📞 *Teléfono cliente:* {telefono_cliente}
🕒 *Hora aprox. de entrega:* {hora_entrega}
📝 *Comentarios:* {comentarios}
🏠 *Dirección:* {direccion}
📍 *Ubicación de entrega:*
{ubicacion_maps}
📏 *Distancia:* {distancia}
🛵 *Motorizado:* {repartidor}
🏍️ *Vehículo:* {vehiculo_repartidor}
🔢 *Placa:* {placa_repartidor}
────────────────────
💰 *CUENTAS Y LIQUIDACIÓN MOTORIZADO:*
• Mercadería: {mercaderia}
• Tarifa Servicio Envío: {tarifa_envio}
• Total a Cobrar: {total}
• Método de Pago: {metodo_pago}
• Banco: {banco}
• Pago y Cambio: {cambio_cliente}
👉 *Liquidación:* {liquidacion_motorizado}"""

data class StoreAndPricingConfig(
    val storeName: String = "Tienda Matriz",
    val storePlusCode: String = "5M5V+9P Managua",
    val storeMapsUrl: String = "https://maps.app.goo.gl/mv39EgWrVBGNy1GJ7",
    val storeLat: Double = 12.158438,
    val storeLng: Double = -86.305688,
    val currencySymbol: String = "C$",
    val usdExchangeRate: Double = 36.60,
    val minimumFare: Double = 40.0,
    val includedKmInMinimum: Double = 2.0,
    val costPerExtraKm: Double = 10.0,
    val defaultCalculationMode: DistanceCalculationMode = DistanceCalculationMode.OSRM_DRIVING,
    val straightLineFactor: Double = 1.30,
    val businessStartHour: Int = 9,
    val businessEndHour: Int = 17,
    val weekdayOpenText: String = "09:00",
    val weekdayCloseText: String = "05:00",
    val saturdayEnabled: Boolean = true,
    val saturdayOpenText: String = "09:00",
    val saturdayCloseText: String = "12:00",
    val sundayEnabled: Boolean = false,
    val sundayOpenText: String = "10:00",
    val sundayCloseText: String = "02:00",
    val autoDetectOffHours: Boolean = true,
    val offHoursSurchargeType: SurchargeType = SurchargeType.FIXED,
    val offHoursSurchargeValue: Double = 25.0,
    val holidaySurchargeType: SurchargeType = SurchargeType.FIXED,
    val holidaySurchargeValue: Double = 20.0,
    val rainOrHighDemandSurchargeType: SurchargeType = SurchargeType.FIXED,
    val rainOrHighDemandSurchargeValue: Double = 20.0,
    val roundingMode: RoundingMode = RoundingMode.MULTIPLE_5,
    val defaultShareFormat: ShareOutputFormat = ShareOutputFormat.WHATSAPP_TEXT,
    val preferentialThreshold: Double = 150.0,
    val preferentialDiscountPercent: Double = 15.0,
    val preferentialAutoPrompt: Boolean = true,
    val customerMessageTemplate: String = DEFAULT_CUSTOMER_MESSAGE_TEMPLATE,
    val driverDispatchTemplate: String = DEFAULT_DRIVER_DISPATCH_TEMPLATE
) {
    val storeCoordinate: GeoCoordinate
        get() = GeoCoordinate(storeLat, storeLng)
}

data class RouteResult(
    val straightLineKm: Double,
    val adjustedStraightLineKm: Double,
    val osrmDrivingKm: Double?,
    val osrmDurationMinutes: Double?,
    val routeGeometry: List<GeoCoordinate>,
    val usedMode: DistanceCalculationMode,
    val effectiveDistanceKm: Double,
    val fallbackReason: String? = null
)

data class QuoteBreakdown(
    val effectiveDistanceKm: Double,
    val straightLineKm: Double,
    val adjustedStraightLineKm: Double,
    val osrmDrivingKm: Double?,
    val durationMinutes: Double?,
    val usedMode: DistanceCalculationMode,
    val baseMinimumFare: Double,
    val includedKm: Double,
    val extraKm: Double,
    val costPerExtraKm: Double,
    val extraDistanceCharge: Double,
    val subtotalBeforeSurcharges: Double,
    val offHoursApplied: Boolean,
    val offHoursCharge: Double,
    val holidayApplied: Boolean,
    val holidayCharge: Double,
    val rainApplied: Boolean,
    val rainCharge: Double,
    val manualExtraAdjustment: Double,
    val selectedZoneName: String? = null,
    val rawTotal: Double,
    val finalRoundedTotal: Double,
    val roundingDifference: Double,
    val customTotalOverride: Double? = null
) {
    val effectiveTotal: Double
        get() = customTotalOverride ?: finalRoundedTotal
}

data class SavedQuoteRecord(
    val id: String,
    val dateIso: String = "",
    val timestamp: String,
    val customerNote: String,
    val customerPhone: String = "",
    val orderComments: String = "",
    val approximateDeliveryTime: String = "",
    val receiptPhotoUri: String = "",
    val courierName: String = "Walter",
    val courierInitials: String = "W",
    val courierPhone: String = "",
    val paymentMethod: PaymentMethodType = PaymentMethodType.CASH,
    val transferBank: String = "BAC",
    val paymentDetail: String = "Pago contra entrega",
    val receiptId: String = "#CS-88421",
    val destinationLat: Double = 0.0,
    val destinationLng: Double = 0.0,
    val destinationLabel: String = "",
    val capturedAtTime: String = "",
    val distanceKm: Double = 0.0,
    val durationMinutes: Int = 14,
    val modeLabel: String = "",
    val surchargesSummary: String = "",
    val productAmount: Double = 0.0,
    val deliveryFee: Double = 0.0,
    val totalAmount: Double = 0.0,
    val currencySymbol: String = "C$",
    val orderStatus: OrderStatus = OrderStatus.EN_RUTA,
    val driverSettlementNote: String = "",
    val isDriverPaid: Boolean = false,
    val driverPaidAt: String = "",
    val isPaymentPendingOnDelivery: Boolean = false,
    val partialTransferAmount: Double = 0.0,
    val partialCashAmount: Double = 0.0,
    val cashPaidAmount: Double = 0.0,
    val cashPaidCurrency: CashPaymentCurrency = CashPaymentCurrency.NIO,
    val exchangeRateUsed: Double = 36.60,
    val changeProvider: ChangeProvider = ChangeProvider.NONE,
    val changeAmount: Double = 0.0,
    val storeChangeAdvance: Double = 0.0,
    val cashPaidNioAmount: Double = 0.0,
    val cashPaidUsdAmount: Double = 0.0
) {
    val effectiveStoreChangeAdvance: Double
        get() = if (changeProvider == ChangeProvider.STORE && storeChangeAdvance > 0.009) storeChangeAdvance else 0.0

    val effectiveCashPaidNio: Double
        get() {
            if (paymentMethod != PaymentMethodType.CASH && paymentMethod != PaymentMethodType.MIXED) return 0.0
            return when (cashPaidCurrency) {
                CashPaymentCurrency.MIXED_NIO_USD -> roundToCents(cashPaidNioAmount.coerceAtLeast(0.0))
                CashPaymentCurrency.NIO -> when {
                    cashPaidNioAmount > 0.009 -> roundToCents(cashPaidNioAmount)
                    cashPaidAmount > 0.009 -> roundToCents(cashPaidAmount)
                    currencySymbol.trim() != "$" -> roundToCents(effectiveCashToCollect)
                    else -> 0.0
                }
                CashPaymentCurrency.USD -> 0.0
            }
        }

    val effectiveCashPaidUsd: Double
        get() {
            if (paymentMethod != PaymentMethodType.CASH && paymentMethod != PaymentMethodType.MIXED) return 0.0
            return when (cashPaidCurrency) {
                CashPaymentCurrency.MIXED_NIO_USD -> roundToCents(cashPaidUsdAmount.coerceAtLeast(0.0))
                CashPaymentCurrency.USD -> when {
                    cashPaidUsdAmount > 0.009 -> roundToCents(cashPaidUsdAmount)
                    cashPaidAmount > 0.009 -> roundToCents(cashPaidAmount)
                    else -> 0.0
                }
                CashPaymentCurrency.NIO -> if (cashPaidAmount <= 0.009 && cashPaidNioAmount <= 0.009 && currencySymbol.trim() == "$") {
                    roundToCents(effectiveCashToCollect)
                } else 0.0
            }
        }

    val driverSelfChangeInNio: Double
        get() = if ((paymentMethod == PaymentMethodType.CASH || paymentMethod == PaymentMethodType.MIXED) &&
            changeProvider == ChangeProvider.DRIVER &&
            changeAmount > 0.009 &&
            currencySymbol.trim() != "$"
        ) {
            roundToCents(changeAmount)
        } else 0.0

    val driverNetNioHeld: Double
        get() = roundToCents(effectiveCashPaidNio - driverSelfChangeInNio)

    val driverNetUsdHeld: Double
        get() = roundToCents(effectiveCashPaidUsd)

    val effectiveTransferAmount: Double
        get() = when (paymentMethod) {
            PaymentMethodType.MIXED -> partialTransferAmount.coerceIn(0.0, totalAmount.coerceAtLeast(0.0))
            PaymentMethodType.TRANSFER, PaymentMethodType.POS -> totalAmount.coerceAtLeast(0.0)
            PaymentMethodType.CASH -> 0.0
        }

    val effectiveCashToCollect: Double
        get() = when (paymentMethod) {
            PaymentMethodType.MIXED -> {
                if (partialCashAmount > 0.0 && partialTransferAmount <= 0.0) {
                    partialCashAmount.coerceIn(0.0, totalAmount.coerceAtLeast(0.0))
                } else {
                    (totalAmount.coerceAtLeast(0.0) - effectiveTransferAmount).coerceAtLeast(0.0)
                }
            }
            PaymentMethodType.CASH -> totalAmount.coerceAtLeast(0.0)
            PaymentMethodType.TRANSFER, PaymentMethodType.POS -> 0.0
        }

    val driverCashRetained: Double
        get() = when (paymentMethod) {
            PaymentMethodType.CASH, PaymentMethodType.MIXED -> roundToCents(
                minOf(effectiveCashToCollect + effectiveStoreChangeAdvance, deliveryFee.coerceAtLeast(0.0))
            )
            PaymentMethodType.TRANSFER, PaymentMethodType.POS -> 0.0
        }

    val driverPendingFromStore: Double
        get() = when (paymentMethod) {
            PaymentMethodType.CASH -> 0.0
            PaymentMethodType.TRANSFER, PaymentMethodType.POS -> deliveryFee.coerceAtLeast(0.0)
            PaymentMethodType.MIXED -> roundToCents((deliveryFee.coerceAtLeast(0.0) - driverCashRetained).coerceAtLeast(0.0))
        }

    val storeCashOwedByDriver: Double
        get() = when (paymentMethod) {
            PaymentMethodType.CASH -> roundToCents(productAmount.coerceAtLeast(0.0) + effectiveStoreChangeAdvance)
            PaymentMethodType.TRANSFER, PaymentMethodType.POS -> 0.0
            PaymentMethodType.MIXED -> roundToCents(((effectiveCashToCollect + effectiveStoreChangeAdvance) - driverCashRetained).coerceAtLeast(0.0))
        }
}

data class CourierCashCurrencySummary(
    val activeCashOrderCount: Int,
    val totalNioInHand: Double,
    val totalUsdInHand: Double,
    val totalUsdEquivalentInNio: Double,
    val totalStoreChangeAdvance: Double,
    val totalDriverCashRetained: Double,
    val totalStoreCashOwedByDriver: Double
)

fun calculateCourierCashCurrencySummary(
    records: List<SavedQuoteRecord>,
    fallbackExchangeRate: Double = 36.60
): CourierCashCurrencySummary {
    val safeFallbackRate = if (fallbackExchangeRate > 0.0) fallbackExchangeRate else 36.60
    val cashRecords = records.filter {
        it.orderStatus != OrderStatus.CANCELADO &&
            (it.paymentMethod == PaymentMethodType.CASH || it.paymentMethod == PaymentMethodType.MIXED)
    }
    val totalNio = roundToCents(cashRecords.sumOf { it.driverNetNioHeld })
    val totalUsd = roundToCents(cashRecords.sumOf { it.driverNetUsdHeld })
    val totalUsdInNio = roundToCents(
        cashRecords.sumOf { r ->
            val rate = if (r.exchangeRateUsed > 0.0) r.exchangeRateUsed else safeFallbackRate
            r.driverNetUsdHeld * rate
        }
    )
    val totalAdvance = roundToCents(cashRecords.sumOf { it.effectiveStoreChangeAdvance })
    val totalRetained = roundToCents(cashRecords.sumOf { it.driverCashRetained })
    val totalStoreOwed = roundToCents(cashRecords.sumOf { it.storeCashOwedByDriver })

    return CourierCashCurrencySummary(
        activeCashOrderCount = cashRecords.size,
        totalNioInHand = totalNio,
        totalUsdInHand = totalUsd,
        totalUsdEquivalentInNio = totalUsdInNio,
        totalStoreChangeAdvance = totalAdvance,
        totalDriverCashRetained = totalRetained,
        totalStoreCashOwedByDriver = totalStoreOwed
    )
}
