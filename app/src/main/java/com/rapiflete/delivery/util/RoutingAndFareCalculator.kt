package com.rapiflete.delivery.util

import com.rapiflete.delivery.model.CashChangeDetails
import com.rapiflete.delivery.model.CashPaymentCurrency
import com.rapiflete.delivery.model.ChangeProvider
import com.rapiflete.delivery.model.CourierDriver
import com.rapiflete.delivery.model.DistanceCalculationMode
import com.rapiflete.delivery.model.FrozenDestination
import com.rapiflete.delivery.model.GeoCoordinate
import com.rapiflete.delivery.model.PaymentMethodType
import com.rapiflete.delivery.model.QuoteBreakdown
import com.rapiflete.delivery.model.RoundingMode
import com.rapiflete.delivery.model.RouteResult
import com.rapiflete.delivery.model.SpecialZoneRule
import com.rapiflete.delivery.model.StoreAndPricingConfig
import com.rapiflete.delivery.model.SurchargeType
import com.rapiflete.delivery.model.TransferBankType
import com.rapiflete.delivery.model.calculateCashChange
import com.rapiflete.delivery.model.calculateMixedPaymentSettlement
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Calendar
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

object RoutingAndFareCalculator {

    private const val EARTH_RADIUS_KM = 6371.0088

    /**
     * Calcula la distancia en línea recta (Haversine) en kilómetros entre dos coordenadas.
     */
    fun calculateHaversineKm(from: GeoCoordinate, to: GeoCoordinate): Double {
        val dLat = Math.toRadians(to.latitude - from.latitude)
        val dLon = Math.toRadians(to.longitude - from.longitude)
        val lat1 = Math.toRadians(from.latitude)
        val lat2 = Math.toRadians(to.latitude)

        val a = sin(dLat / 2) * sin(dLat / 2) +
            sin(dLon / 2) * sin(dLon / 2) * cos(lat1) * cos(lat2)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        return EARTH_RADIUS_KM * c
    }

    /**
     * Consulta la ruta real de manejo por calles usando el servidor público OSRM (OpenStreetMap)
     * y calcula también la distancia en línea recta + factor de ajuste para permitir comparar o alternar.
     */
    suspend fun calculateRoute(
        origin: GeoCoordinate,
        destination: GeoCoordinate,
        preferredMode: DistanceCalculationMode,
        straightLineFactor: Double
    ): RouteResult = withContext(Dispatchers.IO) {
        val straightKm = calculateHaversineKm(origin, destination)
        val adjustedStraightKm = straightKm * straightLineFactor.coerceAtLeast(1.0)

        var osrmKm: Double? = null
        var osrmMinutes: Double? = null
        var geometryPoints: List<GeoCoordinate> = listOf(origin, destination)
        var fallbackNote: String? = null

        val osrmEndpoints = listOf(
            "https://router.project-osrm.org/route/v1/driving/${origin.longitude},${origin.latitude};${destination.longitude},${destination.latitude}?overview=full&geometries=geojson",
            "https://routing.openstreetmap.de/routed-car/route/v1/driving/${origin.longitude},${origin.latitude};${destination.longitude},${destination.latitude}?overview=full&geometries=geojson"
        )

        for (endpoint in osrmEndpoints) {
            try {
                val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 6000
                    readTimeout = 6000
                    setRequestProperty("User-Agent", "RapiFleteDeliveryApp/1.0 (Android)")
                }
                if (conn.responseCode == 200) {
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    val json = JSONObject(body)
                    if (json.optString("code") == "Ok") {
                        val routes = json.getJSONArray("routes")
                        if (routes.length() > 0) {
                            val firstRoute = routes.getJSONObject(0)
                            val distanceMeters = firstRoute.getDouble("distance")
                            val durationSeconds = firstRoute.getDouble("duration")
                            osrmKm = distanceMeters / 1000.0
                            osrmMinutes = durationSeconds / 60.0

                            val coordsArray = firstRoute
                                .optJSONObject("geometry")
                                ?.optJSONArray("coordinates")
                            if (coordsArray != null && coordsArray.length() > 1) {
                                val pts = ArrayList<GeoCoordinate>(coordsArray.length())
                                for (i in 0 until coordsArray.length()) {
                                    val pair = coordsArray.getJSONArray(i)
                                    val lon = pair.getDouble(0)
                                    val lat = pair.getDouble(1)
                                    pts.add(GeoCoordinate(lat, lon))
                                }
                                geometryPoints = pts
                            }
                            conn.disconnect()
                            break
                        }
                    }
                }
                conn.disconnect()
            } catch (_: Exception) {
                // Intentar siguiente mirror OSRM o usar línea recta ajustada
            }
        }

        val actualModeUsed: DistanceCalculationMode
        val effectiveKm: Double

        if (preferredMode == DistanceCalculationMode.OSRM_DRIVING) {
            if (osrmKm != null) {
                actualModeUsed = DistanceCalculationMode.OSRM_DRIVING
                effectiveKm = osrmKm
            } else {
                actualModeUsed = DistanceCalculationMode.STRAIGHT_LINE_ADJUSTED
                effectiveKm = adjustedStraightKm
                fallbackNote = "Sin conexión a OSRM; usando línea recta × ${String.format(Locale.US, "%.2f", straightLineFactor)}"
            }
        } else {
            actualModeUsed = DistanceCalculationMode.STRAIGHT_LINE_ADJUSTED
            effectiveKm = adjustedStraightKm
        }

        RouteResult(
            straightLineKm = straightKm,
            adjustedStraightLineKm = adjustedStraightKm,
            osrmDrivingKm = osrmKm,
            osrmDurationMinutes = osrmMinutes,
            routeGeometry = geometryPoints,
            usedMode = actualModeUsed,
            effectiveDistanceKm = effectiveKm,
            fallbackReason = fallbackNote
        )
    }

    /**
     * Determina si la hora actual está fuera del horario comercial configurado.
     */
    fun isCurrentlyOffHours(startHour: Int, endHour: Int, calendar: Calendar = Calendar.getInstance()): Boolean {
        val currentHour = calendar.get(Calendar.HOUR_OF_DAY)
        val currentMinute = calendar.get(Calendar.MINUTE)
        val timeInMinutes = currentHour * 60 + currentMinute
        val startInMinutes = startHour.coerceIn(0, 23) * 60
        val endInMinutes = endHour.coerceIn(0, 23) * 60

        return if (startInMinutes < endInMinutes) {
            timeInMinutes < startInMinutes || timeInMinutes >= endInMinutes
        } else if (startInMinutes > endInMinutes) {
            // Horario que cruza medianoche
            timeInMinutes < startInMinutes && timeInMinutes >= endInMinutes
        } else {
            false
        }
    }

    /**
     * Calcula el desglose completo de la cotización de envío según la distancia, tarifa mínima,
     * kilómetros incluidos, costo por km adicional, recargos y redondeo.
     */
    fun calculateQuoteBreakdown(
        route: RouteResult,
        modeOverride: DistanceCalculationMode,
        config: StoreAndPricingConfig,
        applyOffHours: Boolean,
        applyHoliday: Boolean,
        applyRainOrDemand: Boolean,
        manualExtraAdjustment: Double = 0.0,
        activeZone: SpecialZoneRule? = null,
        destinationCoord: GeoCoordinate? = null
    ): QuoteBreakdown {
        val effectiveKm = when (modeOverride) {
            DistanceCalculationMode.OSRM_DRIVING -> route.osrmDrivingKm ?: route.adjustedStraightLineKm
            DistanceCalculationMode.STRAIGHT_LINE_ADJUSTED -> route.adjustedStraightLineKm
        }

        val actualMode = if (modeOverride == DistanceCalculationMode.OSRM_DRIVING && route.osrmDrivingKm != null) {
            DistanceCalculationMode.OSRM_DRIVING
        } else {
            DistanceCalculationMode.STRAIGHT_LINE_ADJUSTED
        }

        val baseMinimumFare: Double
        val includedKm: Double
        val extraKm: Double
        val effectiveExtraKmRate: Double

        if (activeZone != null) {
            baseMinimumFare = activeZone.basePrice
            includedKm = activeZone.radiusKm.coerceAtLeast(0.0)
            effectiveExtraKmRate = if (activeZone.appliesExtraKm) activeZone.extraKmPrice.coerceAtLeast(0.0) else 0.0
            if (activeZone.appliesExtraKm && destinationCoord != null) {
                val zoneCenter = GeoCoordinate(activeZone.centerLat, activeZone.centerLng)
                val distFromZoneCenter = calculateHaversineKm(zoneCenter, destinationCoord)
                extraKm = max(0.0, distFromZoneCenter - includedKm)
            } else {
                extraKm = 0.0
            }
        } else {
            baseMinimumFare = config.minimumFare
            includedKm = config.includedKmInMinimum.coerceAtLeast(0.0)
            effectiveExtraKmRate = config.costPerExtraKm.coerceAtLeast(0.0)
            extraKm = max(0.0, effectiveKm - includedKm)
        }

        val extraDistanceCharge = extraKm * effectiveExtraKmRate
        val subtotalBeforeSurcharges = max(
            baseMinimumFare,
            baseMinimumFare + extraDistanceCharge
        )

        val offHoursCharge = if (applyOffHours) {
            computeSurcharge(subtotalBeforeSurcharges, config.offHoursSurchargeType, config.offHoursSurchargeValue)
        } else {
            0.0
        }

        val holidayCharge = if (applyHoliday) {
            computeSurcharge(subtotalBeforeSurcharges, config.holidaySurchargeType, config.holidaySurchargeValue)
        } else {
            0.0
        }

        val rainCharge = if (applyRainOrDemand) {
            computeSurcharge(subtotalBeforeSurcharges, config.rainOrHighDemandSurchargeType, config.rainOrHighDemandSurchargeValue)
        } else {
            0.0
        }

        val rawTotal = max(
            baseMinimumFare,
            subtotalBeforeSurcharges + offHoursCharge + holidayCharge + rainCharge + manualExtraAdjustment
        )

        val finalRounded = applyRounding(rawTotal, config.roundingMode)
        val roundingDiff = finalRounded - rawTotal

        return QuoteBreakdown(
            effectiveDistanceKm = effectiveKm,
            straightLineKm = route.straightLineKm,
            adjustedStraightLineKm = route.adjustedStraightLineKm,
            osrmDrivingKm = route.osrmDrivingKm,
            durationMinutes = route.osrmDurationMinutes,
            usedMode = actualMode,
            baseMinimumFare = baseMinimumFare,
            includedKm = includedKm,
            extraKm = extraKm,
            costPerExtraKm = effectiveExtraKmRate,
            extraDistanceCharge = extraDistanceCharge,
            subtotalBeforeSurcharges = subtotalBeforeSurcharges,
            offHoursApplied = applyOffHours,
            offHoursCharge = offHoursCharge,
            holidayApplied = applyHoliday,
            holidayCharge = holidayCharge,
            rainApplied = applyRainOrDemand,
            rainCharge = rainCharge,
            manualExtraAdjustment = manualExtraAdjustment,
            selectedZoneName = activeZone?.name,
            rawTotal = rawTotal,
            finalRoundedTotal = finalRounded,
            roundingDifference = roundingDiff
        )
    }

    private fun computeSurcharge(baseAmount: Double, type: SurchargeType, value: Double): Double {
        if (value <= 0.0) return 0.0
        return when (type) {
            SurchargeType.FIXED -> value
            SurchargeType.PERCENTAGE -> baseAmount * (value / 100.0)
        }
    }

    fun applyRounding(amount: Double, mode: RoundingMode): Double {
        return when (mode) {
            RoundingMode.NONE -> (amount * 100.0).roundToInt() / 100.0
            RoundingMode.MULTIPLE_5 -> {
                val step = 5.0
                (amount / step).roundToInt() * step
            }
            RoundingMode.MULTIPLE_10 -> {
                val step = 10.0
                (amount / step).roundToInt() * step
            }
        }
    }

    /**
     * Calcula la tarifa preferencial sugerida cuando el monto calculado supera el umbral razonable.
     * Por ejemplo: Para una tarifa calculada de C$ 175 con umbral de C$ 150 y reducción del 15%,
     * devuelve exactamente C$ 150 (con redondeo a múltiplos de 5).
     */
    fun calculatePreferentialFare(
        calculatedTotal: Double,
        threshold: Double,
        discountPercent: Double,
        roundingMode: RoundingMode
    ): Double {
        if (calculatedTotal <= threshold) return calculatedTotal
        val discounted = calculatedTotal * (1.0 - (discountPercent.coerceIn(0.0, 99.0) / 100.0))
        val bounded = maxOf(threshold, discounted)
        return applyRounding(bounded, roundingMode)
    }

    fun formatMoney(amount: Double, currencySymbol: String): String {
        val rounded = kotlin.math.round(amount * 100.0) / 100.0
        val whole = rounded.toLong()
        val isWhole = kotlin.math.abs(rounded - whole.toDouble()) < 0.005
        return if (isWhole) {
            "$currencySymbol $whole"
        } else {
            String.format(Locale.US, "%s %.2f", currencySymbol, rounded)
        }
    }

    fun formatCashPaidDisplay(details: CashChangeDetails, currencySymbol: String): String {
        if (details.paidCurrency == CashPaymentCurrency.MIXED_NIO_USD) {
            val rateStr = String.format(Locale.US, "%.2f", details.exchangeRate)
            return when {
                details.paidUsdAmount > 0.009 && details.paidNioAmount > 0.009 -> {
                    val usdEquiv = details.paidUsdAmount * details.exchangeRate
                    "${formatMoney(details.paidUsdAmount, "$")} (equiv. ${formatMoney(usdEquiv, "C$")}) + ${formatMoney(details.paidNioAmount, "C$")} = ${formatMoney(details.equivalentPaidInBase, currencySymbol)} al T/C $rateStr"
                }
                details.paidUsdAmount > 0.009 -> {
                    "${formatMoney(details.paidUsdAmount, "$")} (equiv. ${formatMoney(details.equivalentPaidInBase, currencySymbol)} al T/C $rateStr)"
                }
                else -> formatMoney(details.paidNioAmount, "C$")
            }
        }
        val paidStr = formatMoney(details.paidAmount, details.paidCurrency.symbol)
        return if (details.isForeignCurrencyPayment) {
            val rateStr = String.format(Locale.US, "%.2f", details.exchangeRate)
            "$paidStr (equiv. ${formatMoney(details.equivalentPaidInBase, currencySymbol)} al T/C $rateStr)"
        } else {
            paidStr
        }
    }

    fun formatCashChangeForCustomer(details: CashChangeDetails, currencySymbol: String): String {
        if (!details.hasCashPaymentSpecified) return ""
        val paidDisplay = formatCashPaidDisplay(details, currencySymbol)
        return when {
            details.hasChangeDue -> "Paga con $paidDisplay • Cambio a recibir: ${formatMoney(details.changeDueInBase, currencySymbol)}"
            details.isExactPayment -> "Paga con $paidDisplay • Pago exacto"
            else -> "Paga con $paidDisplay (faltan ${formatMoney(details.shortfallInBase, currencySymbol)})"
        }
    }

    fun formatCashChangeForDriver(details: CashChangeDetails, currencySymbol: String): String {
        if (!details.hasCashPaymentSpecified) return ""
        val paidDisplay = formatCashPaidDisplay(details, currencySymbol)
        return when {
            details.hasChangeDue -> {
                val changeStr = formatMoney(details.changeDueInBase, currencySymbol)
                val providerText = if (details.effectiveChangeProvider == ChangeProvider.STORE) {
                    "🏪 Tienda entrega $changeStr de cambio al motorizado"
                } else {
                    "🛵 Cambio lo pone el motorizado"
                }
                "Cliente paga con $paidDisplay → Entregar cambio: *$changeStr* ($providerText)"
            }
            details.isExactPayment -> "Cliente paga con $paidDisplay — Pago exacto (sin cambio)"
            else -> "Cliente paga con $paidDisplay (faltan ${formatMoney(details.shortfallInBase, currencySymbol)} por completar)"
        }
    }

    fun suggestQuickCashTenderAmounts(
        cashToCollectInBase: Double,
        paidCurrency: CashPaymentCurrency,
        baseCurrencySymbol: String = "C$",
        exchangeRate: Double = 36.60
    ): List<Double> {
        val safeRate = if (exchangeRate > 0.0) exchangeRate else 36.60
        val baseIsUsd = baseCurrencySymbol.trim() == "$"
        val safeCollect = cashToCollectInBase.coerceAtLeast(0.0)
        val neededInPaid = when {
            (baseIsUsd && paidCurrency == CashPaymentCurrency.USD) ||
                (!baseIsUsd && paidCurrency == CashPaymentCurrency.NIO) -> safeCollect
            !baseIsUsd && paidCurrency == CashPaymentCurrency.USD -> safeCollect / safeRate
            else -> safeCollect * safeRate
        }

        if (paidCurrency == CashPaymentCurrency.NIO) {
            val baseDenoms = listOf(200.0, 500.0, 1000.0, 1500.0, 2000.0)
            if (neededInPaid <= 0.009) return baseDenoms
            val candidates = linkedSetOf<Double>()
            val next100 = (kotlin.math.floor(neededInPaid / 100.0) + 1.0) * 100.0
            if (next100 - neededInPaid > 0.009) {
                candidates.add(next100)
            }
            baseDenoms.filterTo(candidates) { it > neededInPaid + 0.009 }
            if (neededInPaid >= 2000.0) {
                val next500 = (kotlin.math.floor(neededInPaid / 500.0) + 1.0) * 500.0
                val next1000 = (kotlin.math.floor(neededInPaid / 1000.0) + 1.0) * 1000.0
                if (next500 - neededInPaid > 0.009) candidates.add(next500)
                if (next1000 - neededInPaid > 0.009) candidates.add(next1000)
            }
            return candidates.sorted().take(5)
        } else {
            val defaultUsdDenoms = listOf(5.0, 10.0, 20.0, 50.0, 100.0)
            if (neededInPaid <= 0.009) return defaultUsdDenoms
            val usdChoices = listOf(5.0, 10.0, 20.0, 30.0, 40.0, 50.0, 100.0)
            val candidates = linkedSetOf<Double>()
            usdChoices.filterTo(candidates) { it > neededInPaid + 0.009 }
            if (neededInPaid >= 100.0) {
                val next20 = (kotlin.math.floor(neededInPaid / 20.0) + 1.0) * 20.0
                val next50 = (kotlin.math.floor(neededInPaid / 50.0) + 1.0) * 50.0
                if (next20 - neededInPaid > 0.009) candidates.add(next20)
                if (next50 - neededInPaid > 0.009) candidates.add(next50)
            }
            return candidates.sorted().take(5)
        }
    }

    fun buildScheduleSummaryLine(config: StoreAndPricingConfig): String {
        val parts = mutableListOf<String>()
        if (config.weekdayOpenText.isNotBlank() && config.weekdayCloseText.isNotBlank()) {
            parts.add("Lun a Vie: ${config.weekdayOpenText} - ${config.weekdayCloseText}")
        }
        if (config.saturdayEnabled && config.saturdayOpenText.isNotBlank() && config.saturdayCloseText.isNotBlank()) {
            parts.add("Sáb: ${config.saturdayOpenText} - ${config.saturdayCloseText}")
        }
        if (config.sundayEnabled && config.sundayOpenText.isNotBlank() && config.sundayCloseText.isNotBlank()) {
            parts.add("Dom: ${config.sundayOpenText} - ${config.sundayCloseText}")
        }
        return parts.joinToString(" | ")
    }

    /**
     * Resuelve una plantilla reemplazando cada etiqueta {variable} por su valor formateado.
     * Si una línea contiene únicamente etiquetas y todas están vacías (o en blanco), se omite la línea completa
     * para no dejar encabezados sueltos o vacíos.
     */
    fun resolveTemplate(template: String, variables: Map<String, String>): String {
        val tokenRegex = Regex("\\{([a-zA-Z0-9_]+)\\}")
        val lines = template.lines()
        val keptLines = mutableListOf<String>()

        for (rawLine in lines) {
            val matches = tokenRegex.findAll(rawLine).toList()
            if (matches.isNotEmpty()) {
                val allTokensBlank = matches.all { match ->
                    val key = match.groupValues[1]
                    variables[key].isNullOrBlank()
                }
                if (allTokensBlank) {
                    continue
                }
            }

            var line = rawLine
            for (match in matches) {
                val key = match.groupValues[1]
                val value = variables[key] ?: ""
                line = line.replace("{${key}}", value)
            }
            keptLines.add(line)
        }

        return keptLines.joinToString("\n").replace(Regex("\n{3,}"), "\n\n").trim()
    }

    /**
     * Genera el texto listo para pegar en el chat de WhatsApp del cliente.
     * - Sin tiempo estimado de ruta (el motorizado puede llevar varios envíos).
     * - En distancia sin el paréntesis "(Ruta Calles)".
     * - "Destino:" seguido únicamente de la dirección.
     * - Incluye Persona que recibe, Teléfono del cliente, Hora aproximada de entrega, Comentarios del pedido,
     *   datos del motorizado (si tiene habilitados los checks de visibilidad) y los horarios habilitados de la tienda.
     * - Sin decir "tarifa base", mostrando la tarifa mínima + tarifa de distancia (o cálculo por km) y el total de envío.
     * - Si el usuario editó manualmente el monto final acordado (customTotalOverride), usa ese total.
     */
    fun buildCustomerWhatsAppSummary(
        config: StoreAndPricingConfig,
        destination: FrozenDestination,
        quote: QuoteBreakdown,
        customerNote: String,
        customerPhone: String = "",
        orderComments: String = "",
        approximateDeliveryTime: String = "",
        courier: CourierDriver? = null,
        paymentMethod: PaymentMethodType? = null,
        transferBank: TransferBankType = TransferBankType.BAC,
        productAmount: Double = 0.0,
        isPaymentPendingOnDelivery: Boolean = false,
        receiptCode: String = "",
        partialTransferAmount: Double = 0.0,
        cashPaidAmount: Double = 0.0,
        cashPaidCurrency: CashPaymentCurrency = CashPaymentCurrency.NIO,
        changeProvider: ChangeProvider = ChangeProvider.NONE,
        cashPaidNioAmount: Double = 0.0,
        cashPaidUsdAmount: Double = 0.0
    ): String {
        val cur = config.currencySymbol
        val deliveryFee = quote.effectiveTotal
        val grandTotal = productAmount + deliveryFee
        val mixed = if (paymentMethod == PaymentMethodType.MIXED) {
            calculateMixedPaymentSettlement(productAmount, deliveryFee, partialTransferAmount)
        } else null
        val cashToCollectForChange = when (paymentMethod) {
            PaymentMethodType.CASH -> grandTotal
            PaymentMethodType.MIXED -> mixed?.cashToCollect ?: 0.0
            else -> 0.0
        }
        val hasCashSpec = cashPaidAmount > 0.009 || cashPaidNioAmount > 0.009 || cashPaidUsdAmount > 0.009
        val changeDetails = if ((paymentMethod == PaymentMethodType.CASH || paymentMethod == PaymentMethodType.MIXED) && hasCashSpec) {
            calculateCashChange(
                cashToCollectInBase = cashToCollectForChange,
                paidAmount = cashPaidAmount,
                paidCurrency = cashPaidCurrency,
                baseCurrencySymbol = cur,
                exchangeRate = config.usdExchangeRate,
                requestedChangeProvider = changeProvider,
                paidNioAmount = cashPaidNioAmount,
                paidUsdAmount = cashPaidUsdAmount
            )
        } else null
        val customerChangeText = changeDetails?.let { formatCashChangeForCustomer(it, cur) }.orEmpty()

        if (config.customerMessageTemplate.isNotBlank()) {
            val mapUrl = destination.coordinate.toStaticGoogleMapsUrl()
            val destLabelClean = destination.label
                .replace("congelada", "", ignoreCase = true)
                .replace("congelado", "", ignoreCase = true)
                .trim()
                .trimEnd(',', '-')
                .trim()

            val cleanAddress = if (destLabelClean.isNotBlank() && !destLabelClean.startsWith("Ubicación en mapa", ignoreCase = true) && !destLabelClean.startsWith("Punto en mapa", ignoreCase = true)) {
                destLabelClean
            } else {
                "Ubicación enviada en mapa"
            }

            val courierName = if (courier != null && courier.includeNameInCustomerMessage && courier.name.isNotBlank()) {
                courier.name
            } else ""

            val courierPhone = if (courier != null && courier.includePhoneInCustomerMessage && courier.phone.isNotBlank()) {
                courier.phone
            } else ""

            val paymentMethodText = if (paymentMethod != null) {
                when (paymentMethod) {
                    PaymentMethodType.CASH -> "Efectivo al recibir"
                    PaymentMethodType.TRANSFER -> if (isPaymentPendingOnDelivery) {
                        "Transferencia (${transferBank.displayName}) - *Pendiente al recibir entrega*"
                    } else {
                        "Transferencia (${transferBank.displayName}) - *Acreditada / Confirmada*"
                    }
                    PaymentMethodType.POS -> if (isPaymentPendingOnDelivery) {
                        "POS / Tarjeta - *Cobro con datáfono al entregar*"
                    } else {
                        "POS / Tarjeta - *Ya cobrado previamente*"
                    }
                    PaymentMethodType.MIXED -> {
                        val m = mixed ?: calculateMixedPaymentSettlement(productAmount, deliveryFee, partialTransferAmount)
                        if (isPaymentPendingOnDelivery) {
                            "Pago Mixto / Parcial: Transferencia (${transferBank.displayName}: ${formatMoney(m.transferAmount, cur)}, *pendiente al recibir*) + Efectivo (${formatMoney(m.cashToCollect, cur)})"
                        } else {
                            "Pago Mixto / Parcial: Transferencia (${transferBank.displayName}: ${formatMoney(m.transferAmount, cur)}, *acreditada*) + Efectivo al recibir (${formatMoney(m.cashToCollect, cur)})"
                        }
                    }
                }
            } else ""

            val bankText = if (paymentMethod == PaymentMethodType.TRANSFER || paymentMethod == PaymentMethodType.MIXED) transferBank.displayName else ""

            val incText = if (quote.selectedZoneName != null) {
                " (Zona ${quote.selectedZoneName}, radio ${String.format(Locale.US, "%.1f", quote.includedKm)} km)"
            } else if (quote.includedKm > 0) {
                " (incluye ${String.format(Locale.US, "%.1f", quote.includedKm)} km)"
            } else ""
            val fareLines = mutableListOf<String>()
            fareLines.add("• Tarifa base envío$incText: ${formatMoney(quote.baseMinimumFare, cur)}")
            if (quote.extraKm > 0.01) {
                val extraLabel = if (quote.selectedZoneName != null) "Km extra fuera del radio de zona" else "Tarifa de distancia"
                fareLines.add(
                    "• $extraLabel (${String.format(Locale.US, "%.2f", quote.extraKm)} km × ${formatMoney(quote.costPerExtraKm, cur)}/km): +${formatMoney(quote.extraDistanceCharge, cur)}"
                )
            }
            if (quote.offHoursApplied && quote.offHoursCharge > 0) {
                fareLines.add("• Recargo fuera de horario / nocturno: +${formatMoney(quote.offHoursCharge, cur)}")
            }
            if (quote.holidayApplied && quote.holidayCharge > 0) {
                fareLines.add("• Recargo día festivo / fin de semana: +${formatMoney(quote.holidayCharge, cur)}")
            }
            if (quote.rainApplied && quote.rainCharge > 0) {
                fareLines.add("• Recargo lluvia / alta demanda: +${formatMoney(quote.rainCharge, cur)}")
            }
            if (quote.manualExtraAdjustment != 0.0) {
                val sign = if (quote.manualExtraAdjustment > 0) "+" else ""
                fareLines.add("• Cargo adicional: $sign${formatMoney(quote.manualExtraAdjustment, cur)}")
            }
            if (quote.customTotalOverride != null) {
                val diff = quote.finalRoundedTotal - quote.customTotalOverride
                if (diff > 0.01) {
                    fareLines.add("• Descuento Tarifa Preferencial: -${formatMoney(diff, cur)}")
                } else if (diff < -0.01) {
                    fareLines.add("• Cargo adicional acordado: +${formatMoney(-diff, cur)}")
                }
            }
            if (productAmount > 0.0) {
                fareLines.add("🛵 *Subtotal Envío:* ${formatMoney(deliveryFee, cur)}")
            }

            val fareString = if (config.customerMessageTemplate.lines().any { it.trim() == "{tarifa_envio}" }) {
                fareLines.joinToString("\n")
            } else {
                formatMoney(deliveryFee, cur)
            }

            val totalString = if (paymentMethod == PaymentMethodType.MIXED) {
                val m = mixed ?: calculateMixedPaymentSettlement(productAmount, deliveryFee, partialTransferAmount)
                "GRAN TOTAL: ${formatMoney(grandTotal, cur)}\n💳 *Abono por Transferencia (${transferBank.displayName}):* -${formatMoney(m.transferAmount, cur)}\n💵 *SALDO A PAGAR EN EFECTIVO AL RECIBIR:* ${formatMoney(m.cashToCollect, cur)}"
            } else if (productAmount > 0.0) {
                "GRAN TOTAL A PAGAR: ${formatMoney(grandTotal, cur)}"
            } else {
                "TOTAL ENVÍO: ${formatMoney(deliveryFee, cur)}"
            }

            val variables = mapOf(
                "cliente" to customerNote.trim(),
                "telefono_cliente" to customerPhone.trim(),
                "direccion" to cleanAddress,
                "ubicacion_maps" to mapUrl,
                "distancia" to String.format(Locale.US, "%.2f km", quote.effectiveDistanceKm),
                "hora_entrega" to approximateDeliveryTime.trim(),
                "comentarios" to orderComments.trim(),
                "mercaderia" to if (productAmount > 0.0) formatMoney(productAmount, cur) else "",
                "tarifa_envio" to fareString,
                "total" to totalString,
                "abono_transferencia" to (mixed?.let { formatMoney(it.transferAmount, cur) } ?: ""),
                "efectivo_pendiente" to (mixed?.let { formatMoney(it.cashToCollect, cur) } ?: ""),
                "cambio_cliente" to customerChangeText,
                "metodo_pago" to paymentMethodText,
                "banco" to bankText,
                "repartidor" to courierName,
                "telefono_repartidor" to courierPhone,
                "horarios_atencion" to buildScheduleSummaryLine(config),
                "nombre_tienda" to config.storeName,
                "codigo_recibo" to receiptCode.trim()
            )

            val resolved = resolveTemplate(config.customerMessageTemplate, variables)
            return if (customerChangeText.isNotBlank() && !config.customerMessageTemplate.contains("{cambio_cliente}", ignoreCase = true)) {
                val changeLine = "💵 *Pago y cambio:* $customerChangeText"
                val schedulePrefix = "⏰ *Horarios de atención:*"
                if (resolved.contains(schedulePrefix)) {
                    resolved.replace(schedulePrefix, "$changeLine\n$schedulePrefix")
                } else {
                    "$resolved\n$changeLine"
                }
            } else {
                resolved
            }
        }

        val sb = StringBuilder()
        sb.appendLine("🛵 *COTIZACIÓN DE ENVÍO - COLORSHOP DELIVERY*")
        if (customerNote.isNotBlank()) {
            sb.appendLine("👤 *Recibe / Cliente:* $customerNote")
        }
        if (customerPhone.isNotBlank()) {
            sb.appendLine("📞 *Teléfono:* $customerPhone")
        }
        val mapUrl = destination.coordinate.toStaticGoogleMapsUrl()
        val destLabelClean = destination.label
            .replace("congelada", "", ignoreCase = true)
            .replace("congelado", "", ignoreCase = true)
            .trim()
            .trimEnd(',', '-')
            .trim()

        if (destLabelClean.isNotBlank() && !destLabelClean.startsWith("Ubicación en mapa", ignoreCase = true) && !destLabelClean.startsWith("Punto en mapa", ignoreCase = true)) {
            sb.appendLine("📍 *Destino:* $destLabelClean")
            sb.appendLine("🗺️ *Ubicación en mapa:* $mapUrl")
        } else {
            sb.appendLine("📍 *Destino:* Ubicación enviada en mapa")
            sb.appendLine("🗺️ *Ubicación en mapa:* $mapUrl")
        }
        sb.appendLine("📏 *Distancia:* ${String.format(Locale.US, "%.2f km", quote.effectiveDistanceKm)}")
        if (approximateDeliveryTime.isNotBlank()) {
            sb.appendLine("🕒 *Hora aprox. de entrega:* $approximateDeliveryTime")
        }
        if (orderComments.isNotBlank()) {
            sb.appendLine("📝 *Comentarios del pedido:* $orderComments")
        }
        if (courier != null) {
            if (courier.includeNameInCustomerMessage && courier.name.isNotBlank()) {
                sb.appendLine("🛵 *Motorizado asignado:* ${courier.name}")
            }
            if (courier.includePhoneInCustomerMessage && courier.phone.isNotBlank()) {
                sb.appendLine("📱 *Contacto motorizado:* ${courier.phone}")
            }
        }
        if (paymentMethod != null) {
            val paymentText = when (paymentMethod) {
                PaymentMethodType.CASH -> "Efectivo al recibir"
                PaymentMethodType.TRANSFER -> if (isPaymentPendingOnDelivery) {
                    "Transferencia (${transferBank.displayName}) - *Pendiente al recibir entrega*"
                } else {
                    "Transferencia (${transferBank.displayName}) - *Acreditada / Confirmada*"
                }
                PaymentMethodType.POS -> if (isPaymentPendingOnDelivery) {
                    "POS / Tarjeta - *Cobro con datáfono al entregar*"
                } else {
                    "POS / Tarjeta - *Ya cobrado previamente*"
                }
                PaymentMethodType.MIXED -> {
                    val m = calculateMixedPaymentSettlement(productAmount, deliveryFee, partialTransferAmount)
                    if (isPaymentPendingOnDelivery) {
                        "Pago Mixto / Parcial: Transferencia (${transferBank.displayName}: ${formatMoney(m.transferAmount, cur)}, *pendiente al recibir*) + Efectivo (${formatMoney(m.cashToCollect, cur)})"
                    } else {
                        "Pago Mixto / Parcial: Transferencia (${transferBank.displayName}: ${formatMoney(m.transferAmount, cur)}, *acreditada*) + Efectivo al recibir (${formatMoney(m.cashToCollect, cur)})"
                    }
                }
            }
            sb.appendLine("💳 *Método de pago:* $paymentText")
        }
        sb.appendLine("────────────────────")
        if (productAmount > 0.0) {
            sb.appendLine("🛍️ *Total Productos / Mercadería:* ${formatMoney(productAmount, cur)}")
        }
        val incText = if (quote.selectedZoneName != null) {
            " (Zona ${quote.selectedZoneName}, radio ${String.format(Locale.US, "%.1f", quote.includedKm)} km)"
        } else if (quote.includedKm > 0) {
            " (incluye ${String.format(Locale.US, "%.1f", quote.includedKm)} km)"
        } else ""
        sb.appendLine("• Tarifa base envío$incText: ${formatMoney(quote.baseMinimumFare, cur)}")
        if (quote.extraKm > 0.01) {
            val extraLabel = if (quote.selectedZoneName != null) "Km extra fuera del radio de zona" else "Tarifa de distancia"
            sb.appendLine(
                "• $extraLabel (${String.format(Locale.US, "%.2f", quote.extraKm)} km × ${formatMoney(quote.costPerExtraKm, cur)}/km): +${formatMoney(quote.extraDistanceCharge, cur)}"
            )
        }
        if (quote.offHoursApplied && quote.offHoursCharge > 0) {
            sb.appendLine("• Recargo fuera de horario / nocturno: +${formatMoney(quote.offHoursCharge, cur)}")
        }
        if (quote.holidayApplied && quote.holidayCharge > 0) {
            sb.appendLine("• Recargo día festivo / fin de semana: +${formatMoney(quote.holidayCharge, cur)}")
        }
        if (quote.rainApplied && quote.rainCharge > 0) {
            sb.appendLine("• Recargo lluvia / alta demanda: +${formatMoney(quote.rainCharge, cur)}")
        }
        if (quote.manualExtraAdjustment != 0.0) {
            val sign = if (quote.manualExtraAdjustment > 0) "+" else ""
            sb.appendLine("• Cargo adicional: $sign${formatMoney(quote.manualExtraAdjustment, cur)}")
        }
        if (quote.customTotalOverride != null) {
            val diff = quote.finalRoundedTotal - quote.customTotalOverride
            if (diff > 0.01) {
                sb.appendLine("• Descuento Tarifa Preferencial: -${formatMoney(diff, cur)}")
            } else if (diff < -0.01) {
                sb.appendLine("• Cargo adicional acordado: +${formatMoney(-diff, cur)}")
            }
        }
        if (paymentMethod == PaymentMethodType.MIXED) {
            val m = calculateMixedPaymentSettlement(productAmount, deliveryFee, partialTransferAmount)
            if (productAmount > 0.0) {
                sb.appendLine("🛵 *Subtotal Envío:* ${formatMoney(deliveryFee, cur)}")
            }
            sb.appendLine("────────────────────")
            sb.appendLine("💰 *GRAN TOTAL: ${formatMoney(grandTotal, cur)}*")
            sb.appendLine("💳 *Abono por Transferencia (${transferBank.displayName}):* -${formatMoney(m.transferAmount, cur)}")
            sb.appendLine("💵 *SALDO A PAGAR EN EFECTIVO AL RECIBIR:* ${formatMoney(m.cashToCollect, cur)}")
        } else if (productAmount > 0.0) {
            sb.appendLine("🛵 *Subtotal Envío:* ${formatMoney(deliveryFee, cur)}")
            sb.appendLine("────────────────────")
            sb.appendLine("💰 *GRAN TOTAL A PAGAR: ${formatMoney(grandTotal, cur)}*")
        } else {
            sb.appendLine("────────────────────")
            sb.appendLine("💰 *TOTAL ENVÍO: ${formatMoney(deliveryFee, cur)}*")
        }
        if (customerChangeText.isNotBlank()) {
            sb.appendLine("💵 *Pago y cambio:* $customerChangeText")
        }
        val scheduleSummary = buildScheduleSummaryLine(config)
        if (scheduleSummary.isNotBlank()) {
            sb.append("⏰ *Horarios de atención:* $scheduleSummary")
        }
        return sb.toString().trimEnd()
    }

    /**
     * Construye la nota explicativa para liquidación de cuentas del conductor.
     */
    fun buildDriverSettlementNote(
        paymentMethod: PaymentMethodType,
        transferBank: TransferBankType,
        productAmount: Double,
        deliveryFee: Double,
        currencySymbol: String,
        isPaymentPendingOnDelivery: Boolean = false,
        partialTransferAmount: Double = 0.0,
        cashPaidAmount: Double = 0.0,
        cashPaidCurrency: CashPaymentCurrency = CashPaymentCurrency.NIO,
        usdExchangeRate: Double = 36.60,
        changeProvider: ChangeProvider = ChangeProvider.NONE,
        cashPaidNioAmount: Double = 0.0,
        cashPaidUsdAmount: Double = 0.0
    ): String {
        val cur = currencySymbol
        val grandTotal = productAmount + deliveryFee
        val hasCashSpec = cashPaidAmount > 0.009 || cashPaidNioAmount > 0.009 || cashPaidUsdAmount > 0.009
        return when (paymentMethod) {
            PaymentMethodType.CASH -> {
                val changeDetails = if (hasCashSpec) {
                    calculateCashChange(
                        cashToCollectInBase = grandTotal,
                        paidAmount = cashPaidAmount,
                        paidCurrency = cashPaidCurrency,
                        baseCurrencySymbol = cur,
                        exchangeRate = usdExchangeRate,
                        requestedChangeProvider = changeProvider,
                        paidNioAmount = cashPaidNioAmount,
                        paidUsdAmount = cashPaidUsdAmount
                    )
                } else null
                when {
                    changeDetails != null && changeDetails.storeChangeAdvanceInBase > 0.009 -> {
                        val paidDisplay = formatCashPaidDisplay(changeDetails, cur)
                        val changeStr = formatMoney(changeDetails.changeDueInBase, cur)
                        val totalStoreDeposit = productAmount + changeDetails.storeChangeAdvanceInBase
                        "💵 Cobro Efectivo: Cliente paga con $paidDisplay (Cobro: ${formatMoney(grandTotal, cur)}). Entregar cambio de $changeStr (adelantado por tienda). Te descuentas tu envío (${formatMoney(deliveryFee, cur)}) y depositas a tienda ${formatMoney(totalStoreDeposit, cur)} (Mercadería ${formatMoney(productAmount, cur)} + Cambio tienda $changeStr)."
                    }
                    changeDetails != null && changeDetails.hasChangeDue && changeDetails.effectiveChangeProvider == ChangeProvider.DRIVER -> {
                        val paidDisplay = formatCashPaidDisplay(changeDetails, cur)
                        val changeStr = formatMoney(changeDetails.changeDueInBase, cur)
                        "💵 Cobro Efectivo: Cliente paga con $paidDisplay (Cobro: ${formatMoney(grandTotal, cur)}). Entregas cambio de $changeStr de tu caja. Te descuentas tu envío (${formatMoney(deliveryFee, cur)}) y depositas a tienda por mercadería: ${formatMoney(productAmount, cur)}."
                    }
                    changeDetails != null && changeDetails.hasCashPaymentSpecified -> {
                        val paidDisplay = formatCashPaidDisplay(changeDetails, cur)
                        "💵 Cobro Efectivo: Cobrar ${formatMoney(grandTotal, cur)} (Cliente paga con $paidDisplay). Te descuentas tu envío (${formatMoney(deliveryFee, cur)}). Depositar/liquidar a tienda por mercadería: ${formatMoney(productAmount, cur)} (al final del día o mañana)."
                    }
                    else -> {
                        "💵 Cobro Efectivo: Cobrar ${formatMoney(grandTotal, cur)}. Te descuentas tu envío (${formatMoney(deliveryFee, cur)}). Depositar/liquidar a tienda por mercadería: ${formatMoney(productAmount, cur)} (al final del día o mañana)."
                    }
                }
            }
            PaymentMethodType.TRANSFER -> {
                if (isPaymentPendingOnDelivery) {
                    "💳 Transferencia PENDIENTE (${transferBank.displayName}): El cliente transferirá ${formatMoney(grandTotal, cur)} al momento de la entrega. Verificar comprobante con el cliente o confirmación de tienda antes de entregar el paquete. ColorShop te pagará tu envío (${formatMoney(deliveryFee, cur)}) tras confirmarse."
                } else {
                    "💳 Transferencia (${transferBank.displayName}): Cliente ya pagó a tienda (Cobro al cliente: ${formatMoney(0.0, cur)}). Tienda ColorShop te pagará tu envío (${formatMoney(deliveryFee, cur)}) hoy mismo o mañana."
                }
            }
            PaymentMethodType.POS -> {
                if (isPaymentPendingOnDelivery) {
                    "💳 POS Datáfono PENDIENTE: Cobrar al cliente ${formatMoney(grandTotal, cur)} con datáfono de la tienda al entregar. ColorShop te pagará tu tarifa de envío (${formatMoney(deliveryFee, cur)}) hoy mismo o mañana."
                } else {
                    "💳 POS Tarjeta: Cliente ya pagó con datáfono previamente en tienda (Cobro al cliente: ${formatMoney(0.0, cur)}). Tienda ColorShop te pagará tu tarifa de envío (${formatMoney(deliveryFee, cur)}) hoy mismo o mañana."
                }
            }
            PaymentMethodType.MIXED -> {
                val baseMixed = calculateMixedPaymentSettlement(productAmount, deliveryFee, partialTransferAmount)
                val changeDetails = if (hasCashSpec) {
                    calculateCashChange(
                        cashToCollectInBase = baseMixed.cashToCollect,
                        paidAmount = cashPaidAmount,
                        paidCurrency = cashPaidCurrency,
                        baseCurrencySymbol = cur,
                        exchangeRate = usdExchangeRate,
                        requestedChangeProvider = changeProvider,
                        paidNioAmount = cashPaidNioAmount,
                        paidUsdAmount = cashPaidUsdAmount
                    )
                } else null
                val storeAdvance = changeDetails?.storeChangeAdvanceInBase ?: 0.0
                val mixed = calculateMixedPaymentSettlement(productAmount, deliveryFee, partialTransferAmount, storeAdvance)
                val transferStatus = if (isPaymentPendingOnDelivery) "PENDIENTE (verificar comprobante)" else "ya acreditada"
                val advanceNote = if (storeAdvance > 0.009) {
                    " + Cambio adelantado por tienda: ${formatMoney(storeAdvance, cur)}"
                } else if (changeDetails != null && changeDetails.hasChangeDue && changeDetails.effectiveChangeProvider == ChangeProvider.DRIVER) {
                    " (Cambio ${formatMoney(changeDetails.changeDueInBase, cur)} lo pone el motorizado)"
                } else {
                    ""
                }
                if (mixed.storeOwedByDriver > 0.009) {
                    "🔄 Pago Mixto (${transferBank.displayName} $transferStatus: ${formatMoney(mixed.transferAmount, cur)} + Efectivo: ${formatMoney(mixed.cashToCollect, cur)}$advanceNote): Cobrar en efectivo ${formatMoney(mixed.cashToCollect, cur)} al cliente. Te descuentas tu envío completo (${formatMoney(deliveryFee, cur)}) y depositas a tienda el restante de ${formatMoney(mixed.storeOwedByDriver, cur)}."
                } else if (mixed.storeOwedByDriver <= 0.009 && mixed.driverPendingFromStore <= 0.009) {
                    "🔄 Pago Mixto (${transferBank.displayName} $transferStatus: ${formatMoney(mixed.transferAmount, cur)} + Efectivo: ${formatMoney(mixed.cashToCollect, cur)}$advanceNote): Cobrar en efectivo ${formatMoney(mixed.cashToCollect, cur)} al cliente. Te quedas con ese monto exacto para cubrir tu envío (${formatMoney(deliveryFee, cur)}). Cuentas saldadas (Depositar a tienda: ${formatMoney(0.0, cur)})."
                } else {
                    "🔄 Pago Mixto (${transferBank.displayName} $transferStatus: ${formatMoney(mixed.transferAmount, cur)} + Efectivo: ${formatMoney(mixed.cashToCollect, cur)}$advanceNote): Cobrar en efectivo ${formatMoney(mixed.cashToCollect, cur)} al cliente y conservarlo como parte de tu envío. La tienda ColorShop te pagará el saldo restante de tu envío (${formatMoney(mixed.driverPendingFromStore, cur)})."
                }
            }
        }
    }

    /**
     * Genera el mensaje para el motorizado / repartidor:
     * - Sin salida tienda matriz (solo hay una y ya la conocen).
     * - "Ubicación de entrega:" con el enlace directo de Google Maps.
     * - Sin coordenadas exactas en texto.
     * - Detalle de cobro según forma de pago (Efectivo vs. Transferencia/POS) y liquidación de envío y productos.
     */
    fun buildDriverWhatsAppDispatch(
        config: StoreAndPricingConfig,
        destination: FrozenDestination,
        quote: QuoteBreakdown,
        customerNote: String,
        customerPhone: String = "",
        orderComments: String = "",
        approximateDeliveryTime: String = "",
        productAmount: Double = 0.0,
        paymentMethod: PaymentMethodType = PaymentMethodType.CASH,
        transferBank: TransferBankType = TransferBankType.BAC,
        courier: CourierDriver? = null,
        isPaymentPendingOnDelivery: Boolean = false,
        receiptCode: String = "",
        partialTransferAmount: Double = 0.0,
        cashPaidAmount: Double = 0.0,
        cashPaidCurrency: CashPaymentCurrency = CashPaymentCurrency.NIO,
        changeProvider: ChangeProvider = ChangeProvider.NONE,
        cashPaidNioAmount: Double = 0.0,
        cashPaidUsdAmount: Double = 0.0
    ): String {
        val cur = config.currencySymbol
        val deliveryFee = quote.effectiveTotal
        val grandTotal = productAmount + deliveryFee
        val baseMixed = if (paymentMethod == PaymentMethodType.MIXED) {
            calculateMixedPaymentSettlement(productAmount, deliveryFee, partialTransferAmount)
        } else null
        val cashToCollectForChange = when (paymentMethod) {
            PaymentMethodType.CASH -> grandTotal
            PaymentMethodType.MIXED -> baseMixed?.cashToCollect ?: 0.0
            else -> 0.0
        }
        val hasCashSpec = cashPaidAmount > 0.009 || cashPaidNioAmount > 0.009 || cashPaidUsdAmount > 0.009
        val changeDetails = if ((paymentMethod == PaymentMethodType.CASH || paymentMethod == PaymentMethodType.MIXED) && hasCashSpec) {
            calculateCashChange(
                cashToCollectInBase = cashToCollectForChange,
                paidAmount = cashPaidAmount,
                paidCurrency = cashPaidCurrency,
                baseCurrencySymbol = cur,
                exchangeRate = config.usdExchangeRate,
                requestedChangeProvider = changeProvider,
                paidNioAmount = cashPaidNioAmount,
                paidUsdAmount = cashPaidUsdAmount
            )
        } else null
        val storeChangeAdvance = changeDetails?.storeChangeAdvanceInBase ?: 0.0
        val driverChangeText = changeDetails?.let { formatCashChangeForDriver(it, cur) }.orEmpty()

        if (config.driverDispatchTemplate.isNotBlank()) {
            val mapUrl = destination.coordinate.toStaticGoogleMapsUrl()
            val driverDestLabelClean = destination.label
                .replace("congelada", "", ignoreCase = true)
                .replace("congelado", "", ignoreCase = true)
                .trim()
                .trimEnd(',', '-')
                .trim()

            val cleanAddress = if (driverDestLabelClean.isNotBlank() && !driverDestLabelClean.startsWith("Ubicación", ignoreCase = true) && !driverDestLabelClean.startsWith("Pin", ignoreCase = true) && !driverDestLabelClean.startsWith("Punto", ignoreCase = true) && !driverDestLabelClean.startsWith("Enlace", ignoreCase = true)) {
                driverDestLabelClean
            } else {
                ""
            }

            val paymentMethodText = when (paymentMethod) {
                PaymentMethodType.CASH -> "Efectivo"
                PaymentMethodType.TRANSFER -> if (isPaymentPendingOnDelivery) {
                    "Transferencia (${transferBank.displayName}) - Pendiente al recibir"
                } else {
                    "Transferencia (${transferBank.displayName}) - Ya acreditada"
                }
                PaymentMethodType.POS -> if (isPaymentPendingOnDelivery) {
                    "POS / Tarjeta - Datáfono al entregar"
                } else {
                    "POS / Tarjeta - Ya cobrado"
                }
                PaymentMethodType.MIXED -> if (isPaymentPendingOnDelivery) {
                    "Pago Mixto (Transf. ${transferBank.displayName} pendiente + Efectivo)"
                } else {
                    "Pago Mixto (Transf. ${transferBank.displayName} acreditada + Efectivo)"
                }
            }

            val bankText = if (paymentMethod == PaymentMethodType.TRANSFER || paymentMethod == PaymentMethodType.MIXED) transferBank.displayName else ""

            val settlementText = when (paymentMethod) {
                PaymentMethodType.CASH -> {
                    if (storeChangeAdvance > 0.009) {
                        val totalDeposit = productAmount + storeChangeAdvance
                        "Te descuentas tu envío (${formatMoney(deliveryFee, cur)}). Depositar/liquidar a tienda: *${formatMoney(totalDeposit, cur)}* (Mercadería ${formatMoney(productAmount, cur)} + Cambio entregado por tienda ${formatMoney(storeChangeAdvance, cur)})."
                    } else {
                        "Te descuentas tu envío (${formatMoney(deliveryFee, cur)}). Depositar/liquidar a tienda por mercadería: *${formatMoney(productAmount, cur)}* (al final del día o mañana)."
                    }
                }
                PaymentMethodType.TRANSFER -> {
                    if (isPaymentPendingOnDelivery) {
                        "El cliente transferirá al momento de la entrega al banco ${transferBank.displayName}. Verificar comprobante con el cliente o confirmación de tienda antes de entregar el paquete. ColorShop te pagará tu envío (${formatMoney(deliveryFee, cur)}) tras confirmarse."
                    } else {
                        "La tienda ColorShop te pagará tu envío (${formatMoney(deliveryFee, cur)}) hoy mismo o mañana."
                    }
                }
                PaymentMethodType.POS -> {
                    if (isPaymentPendingOnDelivery) {
                        "Cobrar con datáfono POS de la tienda al cliente el total de ${formatMoney(grandTotal, cur)}. ColorShop te pagará tu tarifa de envío (${formatMoney(deliveryFee, cur)}) hoy mismo o mañana."
                    } else {
                        "La tienda ColorShop te pagará tu tarifa de envío (${formatMoney(deliveryFee, cur)}) hoy mismo o mañana."
                    }
                }
                PaymentMethodType.MIXED -> {
                    val mixed = calculateMixedPaymentSettlement(productAmount, deliveryFee, partialTransferAmount, storeChangeAdvance)
                    val advanceNote = if (storeChangeAdvance > 0.009) {
                        " (incluyendo ${formatMoney(storeChangeAdvance, cur)} de cambio entregado por tienda)"
                    } else ""
                    if (mixed.storeOwedByDriver > 0.009) {
                        "Cobras ${formatMoney(mixed.cashToCollect, cur)} en efectivo al cliente. Te descuentas tu envío completo (${formatMoney(deliveryFee, cur)}) y depositas a tienda el restante: *${formatMoney(mixed.storeOwedByDriver, cur)}*$advanceNote."
                    } else if (mixed.storeOwedByDriver <= 0.009 && mixed.driverPendingFromStore <= 0.009) {
                        "Cobras ${formatMoney(mixed.cashToCollect, cur)} en efectivo al cliente y te lo quedas para cubrir tu envío (${formatMoney(deliveryFee, cur)}). No debes depositar efectivo a tienda (${formatMoney(0.0, cur)})$advanceNote."
                    } else {
                        "Cobras ${formatMoney(mixed.cashToCollect, cur)} en efectivo al cliente como parte de tu envío (${formatMoney(deliveryFee, cur)}). No depositas nada a tienda y ColorShop te pagará el saldo restante de tu envío: *${formatMoney(mixed.driverPendingFromStore, cur)}*."
                    }
                }
            }

            val totalText = when (paymentMethod) {
                PaymentMethodType.CASH -> formatMoney(grandTotal, cur)
                PaymentMethodType.TRANSFER -> {
                    if (isPaymentPendingOnDelivery) {
                        "${formatMoney(grandTotal, cur)} (Transferencia PENDIENTE al recibir)"
                    } else {
                        "${formatMoney(0.0, cur)} (Ya acreditado por Transferencia ${transferBank.displayName})"
                    }
                }
                PaymentMethodType.POS -> {
                    if (isPaymentPendingOnDelivery) {
                        "${formatMoney(grandTotal, cur)} (POS Datáfono PENDIENTE)"
                    } else {
                        "${formatMoney(0.0, cur)} (Ya cobrado previamente con POS en tienda)"
                    }
                }
                PaymentMethodType.MIXED -> {
                    val mixed = calculateMixedPaymentSettlement(productAmount, deliveryFee, partialTransferAmount)
                    if (isPaymentPendingOnDelivery) {
                        "${formatMoney(mixed.cashToCollect, cur)} en Efectivo + Verificar Transf. ${transferBank.displayName} por ${formatMoney(mixed.transferAmount, cur)} (Total pedido: ${formatMoney(grandTotal, cur)})"
                    } else {
                        "${formatMoney(mixed.cashToCollect, cur)} EN EFECTIVO (Abonado por Transf. ${transferBank.displayName}: ${formatMoney(mixed.transferAmount, cur)} de ${formatMoney(grandTotal, cur)})"
                    }
                }
            }

            val variables = mapOf(
                "cliente" to customerNote.trim(),
                "telefono_cliente" to customerPhone.trim(),
                "hora_entrega" to approximateDeliveryTime.trim(),
                "comentarios" to orderComments.trim(),
                "direccion" to cleanAddress,
                "ubicacion_maps" to mapUrl,
                "distancia" to String.format(Locale.US, "%.2f km", quote.effectiveDistanceKm),
                "mercaderia" to if (productAmount > 0.0) formatMoney(productAmount, cur) else "",
                "tarifa_envio" to formatMoney(deliveryFee, cur),
                "total" to totalText,
                "metodo_pago" to paymentMethodText,
                "banco" to bankText,
                "cambio_cliente" to driverChangeText,
                "liquidacion_motorizado" to settlementText,
                "repartidor" to (courier?.name ?: ""),
                "placa_repartidor" to (courier?.plate ?: ""),
                "vehiculo_repartidor" to (courier?.let { "${it.vehicleType} ${it.vehicleModel}".trim() } ?: ""),
                "codigo_recibo" to receiptCode.trim()
            )

            val resolved = resolveTemplate(config.driverDispatchTemplate, variables)
            return if (driverChangeText.isNotBlank() && !config.driverDispatchTemplate.contains("{cambio_cliente}", ignoreCase = true)) {
                val changeLine = "• *Pago y Cambio:* $driverChangeText"
                val settlementMarker = "👉 *Liquidación:*"
                if (resolved.contains(settlementMarker)) {
                    resolved.replace(settlementMarker, "$changeLine\n$settlementMarker")
                } else {
                    "$resolved\n$changeLine"
                }
            } else {
                resolved
            }
        }

        val sb = StringBuilder()
        sb.appendLine("📦 *DESPACHO DE ENVÍO - COLORSHOP DELIVERY*")
        if (customerNote.isNotBlank()) {
            sb.appendLine("👤 *Recibe / Cliente:* $customerNote")
        }
        if (customerPhone.isNotBlank()) {
            sb.appendLine("📞 *Teléfono cliente:* $customerPhone")
        }
        if (approximateDeliveryTime.isNotBlank()) {
            sb.appendLine("🕒 *Hora aprox. de entrega:* $approximateDeliveryTime")
        }
        if (orderComments.isNotBlank()) {
            sb.appendLine("📝 *Comentarios:* $orderComments")
        }
        val mapUrl = destination.coordinate.toStaticGoogleMapsUrl()
        val driverDestLabelClean = destination.label
            .replace("congelada", "", ignoreCase = true)
            .replace("congelado", "", ignoreCase = true)
            .trim()
            .trimEnd(',', '-')
            .trim()

        if (driverDestLabelClean.isNotBlank() && !driverDestLabelClean.startsWith("Ubicación", ignoreCase = true) && !driverDestLabelClean.startsWith("Pin", ignoreCase = true) && !driverDestLabelClean.startsWith("Punto", ignoreCase = true) && !driverDestLabelClean.startsWith("Enlace", ignoreCase = true)) {
            sb.appendLine("🏠 *Dirección:* $driverDestLabelClean")
        }
        sb.appendLine("📍 *Ubicación de entrega:*")
        sb.appendLine(mapUrl)
        sb.appendLine("📏 *Distancia:* ${String.format(Locale.US, "%.2f km", quote.effectiveDistanceKm)}")
        sb.appendLine("────────────────────")
        sb.appendLine("💰 *CUENTAS Y LIQUIDACIÓN MOTORIZADO:*")
        if (productAmount > 0.0) {
            sb.appendLine("• Mercadería / Productos: ${formatMoney(productAmount, cur)}")
        }
        sb.appendLine("• Tarifa Servicio Envío: ${formatMoney(deliveryFee, cur)}")
        when (paymentMethod) {
            PaymentMethodType.CASH -> {
                sb.appendLine("• *Cobro al Cliente (Efectivo):* ${formatMoney(grandTotal, cur)}")
                if (driverChangeText.isNotBlank()) {
                    sb.appendLine("• *Pago y Cambio:* $driverChangeText")
                }
                if (storeChangeAdvance > 0.009) {
                    val totalDeposit = productAmount + storeChangeAdvance
                    sb.appendLine("👉 *Liquidación:* Te descuentas tu envío (${formatMoney(deliveryFee, cur)}). Depositar/liquidar a tienda: *${formatMoney(totalDeposit, cur)}* (Mercadería ${formatMoney(productAmount, cur)} + Cambio entregado por tienda ${formatMoney(storeChangeAdvance, cur)}).")
                } else {
                    sb.appendLine("👉 *Liquidación:* Te descuentas tu envío (${formatMoney(deliveryFee, cur)}). Depositar/liquidar a tienda por mercadería: *${formatMoney(productAmount, cur)}* (al final del día o mañana).")
                }
            }
            PaymentMethodType.TRANSFER -> {
                if (isPaymentPendingOnDelivery) {
                    sb.appendLine("• *Cobro al Cliente (Transferencia PENDIENTE al recibir):* ${formatMoney(grandTotal, cur)}")
                    sb.appendLine("👉 *Liquidación:* El cliente transferirá al momento de la entrega al banco ${transferBank.displayName}. Verificar comprobante con el cliente o confirmación de tienda antes de entregar el paquete. ColorShop te pagará tu envío (${formatMoney(deliveryFee, cur)}) tras confirmarse.")
                } else {
                    sb.appendLine("• *Cobro al Cliente:* ${formatMoney(0.0, cur)} (Ya acreditado por Transferencia ${transferBank.displayName})")
                    sb.appendLine("👉 *Liquidación:* La tienda ColorShop te pagará tu envío (${formatMoney(deliveryFee, cur)}) hoy mismo o mañana.")
                }
            }
            PaymentMethodType.POS -> {
                if (isPaymentPendingOnDelivery) {
                    sb.appendLine("• *Cobro al Cliente (POS Datáfono PENDIENTE):* ${formatMoney(grandTotal, cur)}")
                    sb.appendLine("👉 *Liquidación:* Cobrar con datáfono POS de la tienda al cliente el total de ${formatMoney(grandTotal, cur)}. ColorShop te pagará tu tarifa de envío (${formatMoney(deliveryFee, cur)}) hoy mismo o mañana.")
                } else {
                    sb.appendLine("• *Cobro al Cliente:* ${formatMoney(0.0, cur)} (Ya cobrado previamente con POS en tienda)")
                    sb.appendLine("👉 *Liquidación:* La tienda ColorShop te pagará tu tarifa de envío (${formatMoney(deliveryFee, cur)}) hoy mismo o mañana.")
                }
            }
            PaymentMethodType.MIXED -> {
                val mixed = calculateMixedPaymentSettlement(productAmount, deliveryFee, partialTransferAmount, storeChangeAdvance)
                if (isPaymentPendingOnDelivery) {
                    sb.appendLine("• *Cobro al Cliente:* ${formatMoney(mixed.cashToCollect, cur)} en Efectivo + Verificar Transf. ${transferBank.displayName} por ${formatMoney(mixed.transferAmount, cur)} (Total pedido: ${formatMoney(grandTotal, cur)})")
                } else {
                    sb.appendLine("• *Cobro al Cliente:* ${formatMoney(mixed.cashToCollect, cur)} EN EFECTIVO (Abonado por Transf. ${transferBank.displayName}: ${formatMoney(mixed.transferAmount, cur)} de ${formatMoney(grandTotal, cur)})")
                }
                if (driverChangeText.isNotBlank()) {
                    sb.appendLine("• *Pago y Cambio:* $driverChangeText")
                }
                val advanceNote = if (storeChangeAdvance > 0.009) {
                    " (incluyendo ${formatMoney(storeChangeAdvance, cur)} de cambio entregado por tienda)"
                } else ""
                val settlementDesc = if (mixed.storeOwedByDriver > 0.009) {
                    "Cobras ${formatMoney(mixed.cashToCollect, cur)} en efectivo al cliente. Te descuentas tu envío completo (${formatMoney(deliveryFee, cur)}) y depositas a tienda el restante: *${formatMoney(mixed.storeOwedByDriver, cur)}*$advanceNote."
                } else if (mixed.storeOwedByDriver <= 0.009 && mixed.driverPendingFromStore <= 0.009) {
                    "Cobras ${formatMoney(mixed.cashToCollect, cur)} en efectivo al cliente y te lo quedas para cubrir tu envío (${formatMoney(deliveryFee, cur)}). No debes depositar efectivo a tienda (${formatMoney(0.0, cur)})$advanceNote."
                } else {
                    "Cobras ${formatMoney(mixed.cashToCollect, cur)} en efectivo al cliente como parte de tu envío (${formatMoney(deliveryFee, cur)}). No depositas nada a tienda y ColorShop te pagará el saldo restante de tu envío: *${formatMoney(mixed.driverPendingFromStore, cur)}*."
                }
                sb.appendLine("👉 *Liquidación:* $settlementDesc")
            }
        }
        return sb.toString().trimEnd()
    }
}
