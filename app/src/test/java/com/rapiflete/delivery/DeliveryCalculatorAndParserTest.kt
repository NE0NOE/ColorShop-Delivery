package com.rapiflete.delivery

import com.rapiflete.delivery.model.CashPaymentCurrency
import com.rapiflete.delivery.model.ChangeProvider
import com.rapiflete.delivery.model.CourierDriver
import com.rapiflete.delivery.model.DistanceCalculationMode
import com.rapiflete.delivery.model.FrozenDestination
import com.rapiflete.delivery.model.GeoCoordinate
import com.rapiflete.delivery.model.LineCurrency
import com.rapiflete.delivery.model.OrderStatus
import com.rapiflete.delivery.model.PaymentLine
import com.rapiflete.delivery.model.PaymentLineMethod
import com.rapiflete.delivery.model.PaymentMethodType
import com.rapiflete.delivery.model.RoundingMode
import com.rapiflete.delivery.model.RouteResult
import com.rapiflete.delivery.model.SavedQuoteRecord
import com.rapiflete.delivery.model.StoreAndPricingConfig
import com.rapiflete.delivery.model.SurchargeType
import com.rapiflete.delivery.model.TransferBankType
import com.rapiflete.delivery.model.calculateCashChange
import com.rapiflete.delivery.model.calculateCourierCashCurrencySummary
import com.rapiflete.delivery.model.calculateMixedPaymentSettlement
import com.rapiflete.delivery.model.calculatePaymentLinesSummary
import com.rapiflete.delivery.model.defaultCatalogProducts
import com.rapiflete.delivery.util.LocationParserAndFreezer
import com.rapiflete.delivery.util.RoutingAndFareCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeliveryCalculatorAndParserTest {

    @Test
    fun `decodes store Plus Code 5M5V+9P Managua accurately`() {
        val frozen = LocationParserAndFreezer.parseDirectOrPlusCode(
            rawInput = "5M5V+9P Managua",
            referenceLat = 12.1364,
            referenceLng = -86.2514
        )
        assertNotNull(frozen)
        assertEquals(12.1584375, frozen!!.coordinate.latitude, 0.001)
        assertEquals(-86.3056875, frozen.coordinate.longitude, 0.001)
        assertTrue(frozen.isFrozen)
    }

    @Test
    fun `parses WhatsApp location link and geo URI and freezes coordinates`() {
        val whatsappNormal = LocationParserAndFreezer.parseDirectOrPlusCode(
            "Ubicación compartida: https://maps.google.com/maps?q=12.127541,-86.264102"
        )
        assertNotNull(whatsappNormal)
        assertEquals(12.127541, whatsappNormal!!.coordinate.latitude, 0.00001)
        assertEquals(-86.264102, whatsappNormal.coordinate.longitude, 0.00001)

        val whatsappLiveGeo = LocationParserAndFreezer.parseDirectOrPlusCode(
            "geo:12.141120,-86.279910?q=12.141120,-86.279910(Cliente+Juan)"
        )
        assertNotNull(whatsappLiveGeo)
        assertEquals(12.141120, whatsappLiveGeo!!.coordinate.latitude, 0.00001)
        assertEquals(-86.279910, whatsappLiveGeo.coordinate.longitude, 0.00001)
    }

    @Test
    fun `calculates fare with minimum included km surcharges and rounding`() {
        val config = StoreAndPricingConfig(
            minimumFare = 60.0,
            includedKmInMinimum = 2.0,
            costPerExtraKm = 15.0,
            offHoursSurchargeType = SurchargeType.FIXED,
            offHoursSurchargeValue = 25.0,
            holidaySurchargeType = SurchargeType.FIXED,
            holidaySurchargeValue = 20.0,
            roundingMode = RoundingMode.MULTIPLE_5
        )

        val store = GeoCoordinate(12.158438, -86.305688)
        val dest = GeoCoordinate(12.127541, -86.264102)
        val route = RouteResult(
            straightLineKm = 5.68,
            adjustedStraightLineKm = 7.38,
            osrmDrivingKm = 6.20,
            osrmDurationMinutes = 14.0,
            routeGeometry = listOf(store, dest),
            usedMode = DistanceCalculationMode.OSRM_DRIVING,
            effectiveDistanceKm = 6.20
        )

        // 6.20 km con 2.0 km incluidos = 4.20 km extra * 15 = 63.0
        // Base 60 + 63 = 123.0 + 25 (nocturno) = 148.0 -> redondeado a múltiplo de 5 = 150.0
        val quote = RoutingAndFareCalculator.calculateQuoteBreakdown(
            route = route,
            modeOverride = DistanceCalculationMode.OSRM_DRIVING,
            config = config,
            applyOffHours = true,
            applyHoliday = false,
            applyRainOrDemand = false
        )

        assertEquals(4.20, quote.extraKm, 0.01)
        assertEquals(63.0, quote.extraDistanceCharge, 0.01)
        assertEquals(148.0, quote.rawTotal, 0.01)
        assertEquals(150.0, quote.finalRoundedTotal, 0.01)

        val frozenDest = LocationParserAndFreezer.parseDirectOrPlusCode(
            "geo:12.127541,-86.264102?q=12.127541,-86.264102(Altamira+Managua)"
        )!!

        // Verificar formato de mensaje al cliente (sin tiempo est, sin (Ruta Calles), con Destino:, Tarifa mínima, Tarifa de distancia)
        val customerMsg = RoutingAndFareCalculator.buildCustomerWhatsAppSummary(
            config = config,
            destination = frozenDest,
            quote = quote.copy(customTotalOverride = 135.0),
            customerNote = "María Pérez"
        )
        assertTrue(customerMsg.contains("📍 *Destino:* Altamira Managua"))
        assertTrue(customerMsg.contains("📏 *Distancia:* 6.20 km"))
        assertTrue(!customerMsg.contains("Ruta Calles"))
        assertTrue(!customerMsg.contains("Tiempo est"))
        assertTrue(customerMsg.contains("• Tarifa base envío (incluye 2.0 km): C$ 60"))
        assertTrue(customerMsg.contains("• Tarifa de distancia (4.20 km × C$ 15/km): +C$ 63"))
        assertTrue(customerMsg.contains("💰 *TOTAL ENVÍO: C$ 135*"))

        // Verificar formato de mensaje al motorizado (sin tienda matriz, con Ubicación de entrega, sin coordenadas exactas y sin monto de pago)
        val driverMsg = RoutingAndFareCalculator.buildDriverWhatsAppDispatch(
            config = config,
            destination = frozenDest,
            quote = quote,
            customerNote = "María Pérez"
        )
        assertTrue(driverMsg.contains("📍 *Ubicación de entrega:*"))
        assertTrue(!driverMsg.contains("Salida"))
        assertTrue(!driverMsg.contains("Coordenadas exactas"))
        assertTrue(!driverMsg.contains("Pago estimado"))

        // Verificar extracción de teléfono desde texto de WhatsApp y visibilidad de motorizado + horarios
        val extractedPhone = LocationParserAndFreezer.extractPhoneNumberFromText(
            "Hola, mi número es +505 8844-1122, aquí mi ubicación https://maps.google.com/maps?q=12.127541,-86.264102"
        )
        assertEquals("8844-1122", extractedPhone)

        val courierVisible = CourierDriver(
            id = "c1",
            name = "Carlos Mendoza",
            initials = "CM",
            plate = "M 123-456",
            phone = "+505 8765-4321",
            includeNameInCustomerMessage = true,
            includePhoneInCustomerMessage = false
        )
        val customerMsgWithCourierAndSchedule = RoutingAndFareCalculator.buildCustomerWhatsAppSummary(
            config = config,
            destination = frozenDest,
            quote = quote,
            customerNote = "María Pérez",
            customerPhone = "+505 8844-1122",
            orderComments = "Casa portón negro",
            approximateDeliveryTime = "3:30 PM",
            courier = courierVisible,
            paymentMethod = PaymentMethodType.TRANSFER,
            transferBank = TransferBankType.LAFISE
        )
        assertTrue(customerMsgWithCourierAndSchedule.contains("🛵 *Motorizado asignado:* Carlos Mendoza"))
        assertTrue(!customerMsgWithCourierAndSchedule.contains("+505 8765-4321"))
        assertTrue(customerMsgWithCourierAndSchedule.contains("🕒 *Hora aprox. de entrega:* 3:30 PM"))
        assertTrue(customerMsgWithCourierAndSchedule.contains("💳 *Método de pago:* Transferencia (Lafise)"))
        assertTrue(customerMsgWithCourierAndSchedule.contains("⏰ *Horarios de atención:*"))
    }

    @Test
    fun `driver settlement accounting accurately excludes cash and accumulates electronic debt across days`() {
        val config = StoreAndPricingConfig()

        // 1. Pedido en efectivo de hoy: el motorizado cobra y se descuenta su tarifa (isDriverPaid = true)
        val cashOrderToday = com.rapiflete.delivery.model.SavedQuoteRecord(
            id = "rec-1",
            dateIso = "2026-10-29",
            timestamp = "10:00 AM",
            customerNote = "Cliente Efectivo",
            courierName = "Walter",
            paymentMethod = PaymentMethodType.CASH,
            deliveryFee = 120.0,
            productAmount = 500.0,
            totalAmount = 620.0,
            isDriverPaid = true,
            driverPaidAt = "Auto-descontado en efectivo"
        )

        // 2. Pedido de ayer por transferencia: la tienda le debe la tarifa de delivery al motorizado
        val transferOrderYesterday = com.rapiflete.delivery.model.SavedQuoteRecord(
            id = "rec-2",
            dateIso = "2026-10-28",
            timestamp = "03:15 PM",
            customerNote = "Cliente Ayer Transfer",
            courierName = "Walter",
            paymentMethod = PaymentMethodType.TRANSFER,
            deliveryFee = 150.0,
            productAmount = 800.0,
            totalAmount = 950.0,
            isDriverPaid = false,
            driverPaidAt = ""
        )

        // 3. Pedido de hoy por POS: la tienda le debe la tarifa de delivery al motorizado
        val posOrderToday = com.rapiflete.delivery.model.SavedQuoteRecord(
            id = "rec-3",
            dateIso = "2026-10-29",
            timestamp = "11:30 AM",
            customerNote = "Cliente POS",
            courierName = "Walter",
            paymentMethod = PaymentMethodType.POS,
            deliveryFee = 100.0,
            productAmount = 300.0,
            totalAmount = 400.0,
            isDriverPaid = false,
            driverPaidAt = ""
        )

        val history = listOf(cashOrderToday, transferOrderYesterday, posOrderToday)

        // Filtrar envíos con saldo pendiente a pagar al motorizado:
        // Debe excluir efectivo (porque es auto-descontado) y solo sumar los no pagados de transfer/POS
        val unpaidOrders = history.filter {
            !it.isDriverPaid && it.paymentMethod != PaymentMethodType.CASH
        }

        assertEquals(2, unpaidOrders.size)
        val totalOwedAllTime = unpaidOrders.sumOf { it.deliveryFee }
        // 150 (ayer) + 100 (hoy) = 250
        assertEquals(250.0, totalOwedAllTime, 0.001)

        val unpaidPastDays = unpaidOrders.filter { it.dateIso != "2026-10-29" }
        assertEquals(1, unpaidPastDays.size)
        assertEquals(150.0, unpaidPastDays.sumOf { it.deliveryFee }, 0.001)

        val unpaidToday = unpaidOrders.filter { it.dateIso == "2026-10-29" }
        assertEquals(1, unpaidToday.size)
        assertEquals(100.0, unpaidToday.sumOf { it.deliveryFee }, 0.001)

        // Al marcar el pedido de ayer como pagado:
        val updatedYesterday = transferOrderYesterday.copy(isDriverPaid = true, driverPaidAt = "2026-10-29 12:00 PM")
        val updatedHistory = listOf(cashOrderToday, updatedYesterday, posOrderToday)
        val remainingUnpaid = updatedHistory.filter { !it.isDriverPaid && it.paymentMethod != PaymentMethodType.CASH }

        assertEquals(1, remainingUnpaid.size)
        assertEquals(100.0, remainingUnpaid.sumOf { it.deliveryFee }, 0.001)
    }

    @Test
    fun `share output format enum is supported in config`() {
        val configDefault = StoreAndPricingConfig()
        assertEquals(com.rapiflete.delivery.model.ShareOutputFormat.WHATSAPP_TEXT, configDefault.defaultShareFormat)

        val configImage = configDefault.copy(defaultShareFormat = com.rapiflete.delivery.model.ShareOutputFormat.IMAGE_RECEIPT)
        assertEquals(com.rapiflete.delivery.model.ShareOutputFormat.IMAGE_RECEIPT, configImage.defaultShareFormat)
    }

    @Test
    fun `preferential fare calculation accurately reduces 175 to 150 cordobas`() {
        val config = StoreAndPricingConfig(
            preferentialThreshold = 150.0,
            preferentialDiscountPercent = 15.0,
            roundingMode = RoundingMode.MULTIPLE_5
        )

        // 1. Caso exacto del dueño: 175 C$ calculado se reduce a 150 C$
        val preferentialFor175 = RoutingAndFareCalculator.calculatePreferentialFare(
            calculatedTotal = 175.0,
            threshold = config.preferentialThreshold,
            discountPercent = config.preferentialDiscountPercent,
            roundingMode = config.roundingMode
        )
        assertEquals(150.0, preferentialFor175, 0.001)

        // 2. Si la tarifa no excede el umbral (ej. 150 C$ o 120 C$), se mantiene intacta
        val standard150 = RoutingAndFareCalculator.calculatePreferentialFare(
            calculatedTotal = 150.0,
            threshold = config.preferentialThreshold,
            discountPercent = config.preferentialDiscountPercent,
            roundingMode = config.roundingMode
        )
        assertEquals(150.0, standard150, 0.001)

        val standard120 = RoutingAndFareCalculator.calculatePreferentialFare(
            calculatedTotal = 120.0,
            threshold = config.preferentialThreshold,
            discountPercent = config.preferentialDiscountPercent,
            roundingMode = config.roundingMode
        )
        assertEquals(120.0, standard120, 0.001)

        // 3. Ruta muy lejana (ej. 200 C$): 200 * 0.85 = 170 C$ (ahorro de 30 C$)
        val preferentialFor200 = RoutingAndFareCalculator.calculatePreferentialFare(
            calculatedTotal = 200.0,
            threshold = config.preferentialThreshold,
            discountPercent = config.preferentialDiscountPercent,
            roundingMode = config.roundingMode
        )
        assertEquals(170.0, preferentialFor200, 0.001)
    }

    @Test
    fun `customer whatsapp message reflects preferential rate discount line`() {
        val config = StoreAndPricingConfig(currencySymbol = "C$")
        val frozenDest = LocationParserAndFreezer.parseDirectOrPlusCode(
            "geo:12.127541,-86.264102?q=12.127541,-86.264102(Tipitapa+Centro)"
        )!!

        val store = GeoCoordinate(12.158438, -86.305688)
        val route = RouteResult(
            straightLineKm = 14.5,
            adjustedStraightLineKm = 18.8,
            osrmDrivingKm = 15.5,
            osrmDurationMinutes = 35.0,
            routeGeometry = listOf(store, frozenDest.coordinate),
            usedMode = DistanceCalculationMode.OSRM_DRIVING,
            effectiveDistanceKm = 15.5
        )

        // Tarifa mínima 40 (2 km) + 13.5 km * 10 = 175 C$
        val rawQuote = RoutingAndFareCalculator.calculateQuoteBreakdown(
            route = route,
            modeOverride = DistanceCalculationMode.OSRM_DRIVING,
            config = config,
            applyOffHours = false,
            applyHoliday = false,
            applyRainOrDemand = false
        )
        assertEquals(175.0, rawQuote.finalRoundedTotal, 0.01)

        // Aplicar tarifa preferencial acordada de C$ 150
        val quoteWithPreferential = rawQuote.copy(customTotalOverride = 150.0)
        assertEquals(150.0, quoteWithPreferential.effectiveTotal, 0.01)

        val customerMsg = RoutingAndFareCalculator.buildCustomerWhatsAppSummary(
            config = config,
            destination = frozenDest,
            quote = quoteWithPreferential,
            customerNote = "Cliente Ruta Lejana"
        )

        assertTrue(customerMsg.contains("• Tarifa base envío (incluye 2.0 km): C$ 40"))
        assertTrue(customerMsg.contains("• Tarifa de distancia (13.50 km × C$ 10/km): +C$ 135"))
        assertTrue(customerMsg.contains("• Descuento Tarifa Preferencial: -C$ 25"))
        assertTrue(customerMsg.contains("💰 *TOTAL ENVÍO: C$ 150*"))
    }

    @Test
    fun `zone detector automatically identifies Ciudad Sandino Ticuantepe and Tipitapa and excludes urban Managua`() {
        val testZones = listOf(
            com.rapiflete.delivery.model.SpecialZoneRule(id = "z1", name = "Ciudad Sandino", basePrice = 100.0),
            com.rapiflete.delivery.model.SpecialZoneRule(id = "z2", name = "Ticuantepe", basePrice = 120.0),
            com.rapiflete.delivery.model.SpecialZoneRule(id = "z3", name = "Tipitapa", basePrice = 120.0)
        )

        // 1. Ciudad Sandino por coordenadas y por texto
        val sandinoByCoord = com.rapiflete.delivery.util.ZoneDetector.detectZone(
            coord = GeoCoordinate(12.161, -86.345),
            addressText = "Barrio Bello Amanecer",
            availableZones = testZones
        )
        assertNotNull(sandinoByCoord)
        assertEquals("Ciudad Sandino", sandinoByCoord!!.name)
        assertEquals(100.0, sandinoByCoord.basePrice, 0.01)

        val sandinoByText = com.rapiflete.delivery.util.ZoneDetector.detectZone(
            coord = GeoCoordinate(12.136, -86.251), // coord genérica
            addressText = "Ciudad Sandino, zona 4",
            availableZones = testZones
        )
        assertNotNull(sandinoByText)
        assertEquals("Ciudad Sandino", sandinoByText!!.name)

        // 2. Ticuantepe por coordenadas y por texto
        val ticuantepeByCoord = com.rapiflete.delivery.util.ZoneDetector.detectZone(
            coord = GeoCoordinate(12.023, -86.205),
            addressText = "Calle Principal",
            availableZones = testZones
        )
        assertNotNull(ticuantepeByCoord)
        assertEquals("Ticuantepe", ticuantepeByCoord!!.name)
        assertEquals(120.0, ticuantepeByCoord.basePrice, 0.01)

        // 3. Tipitapa por coordenadas y por texto
        val tipitapaByCoord = com.rapiflete.delivery.util.ZoneDetector.detectZone(
            coord = GeoCoordinate(12.198, -86.096),
            addressText = "Empalme de Tipitapa",
            availableZones = testZones
        )
        assertNotNull(tipitapaByCoord)
        assertEquals("Tipitapa", tipitapaByCoord!!.name)
        assertEquals(120.0, tipitapaByCoord.basePrice, 0.01)

        // 4. Barrio dentro de Managua urbana (Altamira, El Riguero, Linda Vista) -> Tarifa normal (null)
        val managuaUrban = com.rapiflete.delivery.util.ZoneDetector.detectZone(
            coord = GeoCoordinate(12.1364, -86.2514),
            addressText = "El Riguero, Distrito I, Managua",
            availableZones = testZones
        )
        org.junit.Assert.assertNull(managuaUrban)
    }

    @Test
    fun `whatsapp messages never contain congelada and always include clickable Google Maps link`() {
        val config = StoreAndPricingConfig()
        val dest = com.rapiflete.delivery.model.FrozenDestination(
            coordinate = GeoCoordinate(12.145678, -86.265432),
            label = "Ubicación de WhatsApp congelada",
            sourceRawText = "https://maps.google.com/?q=12.145678,-86.265432",
            capturedAtTime = "12:00:00"
        )
        val route = RouteResult(
            straightLineKm = 4.0,
            adjustedStraightLineKm = 5.2,
            osrmDrivingKm = 4.8,
            osrmDurationMinutes = 12.0,
            routeGeometry = listOf(config.storeCoordinate, dest.coordinate),
            usedMode = DistanceCalculationMode.OSRM_DRIVING,
            effectiveDistanceKm = 4.8
        )
        val quote = RoutingAndFareCalculator.calculateQuoteBreakdown(
            route = route,
            modeOverride = DistanceCalculationMode.OSRM_DRIVING,
            config = config,
            applyOffHours = false,
            applyHoliday = false,
            applyRainOrDemand = false
        )

        val customerMsg = RoutingAndFareCalculator.buildCustomerWhatsAppSummary(
            config = config,
            destination = dest,
            quote = quote,
            customerNote = "Cliente WhatsApp"
        )

        // Comprobar que NO contiene 'congelad'
        org.junit.Assert.assertFalse(customerMsg.contains("congelada", ignoreCase = true))
        org.junit.Assert.assertFalse(customerMsg.contains("congelado", ignoreCase = true))

        // Comprobar que incluye el enlace clickeable de Google Maps
        assertTrue(customerMsg.contains("🗺️ *Ubicación en mapa:* https://maps.google.com/?q=12.145678,-86.265432"))

        val driverMsg = RoutingAndFareCalculator.buildDriverWhatsAppDispatch(
            config = config,
            destination = dest,
            quote = quote,
            customerNote = "Cliente WhatsApp"
        )
        org.junit.Assert.assertFalse(driverMsg.contains("congelada", ignoreCase = true))
        assertTrue(driverMsg.contains("https://maps.google.com/?q=12.145678,-86.265432"))
    }

    @Test
    fun `customer message reflects payment pending on delivery state for transfer and pos`() {
        val config = StoreAndPricingConfig()
        val dest = FrozenDestination(
            coordinate = GeoCoordinate(12.145678, -86.265432),
            label = "Managua",
            sourceRawText = "Managua",
            capturedAtTime = "10:00"
        )
        val route = RouteResult(
            straightLineKm = 3.0,
            adjustedStraightLineKm = 3.9,
            osrmDrivingKm = 3.5,
            osrmDurationMinutes = 10.0,
            routeGeometry = listOf(config.storeCoordinate, dest.coordinate),
            usedMode = DistanceCalculationMode.OSRM_DRIVING,
            effectiveDistanceKm = 3.5
        )
        val quote = RoutingAndFareCalculator.calculateQuoteBreakdown(
            route = route,
            modeOverride = DistanceCalculationMode.OSRM_DRIVING,
            config = config,
            applyOffHours = false,
            applyHoliday = false,
            applyRainOrDemand = false
        )

        // Transferencia PENDIENTE
        val msgTransferPending = RoutingAndFareCalculator.buildCustomerWhatsAppSummary(
            config = config,
            destination = dest,
            quote = quote,
            customerNote = "Juan Pérez",
            paymentMethod = PaymentMethodType.TRANSFER,
            transferBank = TransferBankType.BAC,
            isPaymentPendingOnDelivery = true
        )
        assertTrue(msgTransferPending.contains("💳 *Método de pago:* Transferencia (BAC) - *Pendiente al recibir entrega*"))

        // Transferencia CONFIRMADA
        val msgTransferConfirmed = RoutingAndFareCalculator.buildCustomerWhatsAppSummary(
            config = config,
            destination = dest,
            quote = quote,
            customerNote = "Juan Pérez",
            paymentMethod = PaymentMethodType.TRANSFER,
            transferBank = TransferBankType.BAC,
            isPaymentPendingOnDelivery = false
        )
        assertTrue(msgTransferConfirmed.contains("💳 *Método de pago:* Transferencia (BAC) - *Acreditada / Confirmada*"))

        // POS PENDIENTE (datáfono al entregar)
        val msgPosPending = RoutingAndFareCalculator.buildCustomerWhatsAppSummary(
            config = config,
            destination = dest,
            quote = quote,
            customerNote = "Juan Pérez",
            paymentMethod = PaymentMethodType.POS,
            isPaymentPendingOnDelivery = true
        )
        assertTrue(msgPosPending.contains("💳 *Método de pago:* POS / Tarjeta - *Cobro con datáfono al entregar*"))

        // POS YA COBRADO PREVIAMENTE
        val msgPosPaid = RoutingAndFareCalculator.buildCustomerWhatsAppSummary(
            config = config,
            destination = dest,
            quote = quote,
            customerNote = "Juan Pérez",
            paymentMethod = PaymentMethodType.POS,
            isPaymentPendingOnDelivery = false
        )
        assertTrue(msgPosPaid.contains("💳 *Método de pago:* POS / Tarjeta - *Ya cobrado previamente*"))
    }

    @Test
    fun `driver dispatch reflects payment pending on delivery and settlement details`() {
        val config = StoreAndPricingConfig()
        val dest = FrozenDestination(
            coordinate = GeoCoordinate(12.145678, -86.265432),
            label = "Managua",
            sourceRawText = "Managua",
            capturedAtTime = "10:00"
        )
        val route = RouteResult(
            straightLineKm = 3.0,
            adjustedStraightLineKm = 3.9,
            osrmDrivingKm = 3.5,
            osrmDurationMinutes = 10.0,
            routeGeometry = listOf(config.storeCoordinate, dest.coordinate),
            usedMode = DistanceCalculationMode.OSRM_DRIVING,
            effectiveDistanceKm = 3.5
        )
        val quote = RoutingAndFareCalculator.calculateQuoteBreakdown(
            route = route,
            modeOverride = DistanceCalculationMode.OSRM_DRIVING,
            config = config,
            applyOffHours = false,
            applyHoliday = false,
            applyRainOrDemand = false
        )

        // 1. Transferencia PENDIENTE
        val dispatchTransferPending = RoutingAndFareCalculator.buildDriverWhatsAppDispatch(
            config = config,
            destination = dest,
            quote = quote,
            customerNote = "Cliente Transferencia",
            productAmount = 500.0,
            paymentMethod = PaymentMethodType.TRANSFER,
            transferBank = TransferBankType.BAC,
            isPaymentPendingOnDelivery = true
        )
        assertTrue(dispatchTransferPending.contains("Transferencia PENDIENTE al recibir"))
        assertTrue(dispatchTransferPending.contains("El cliente transferirá al momento de la entrega al banco BAC"))
        assertTrue(dispatchTransferPending.contains("Verificar comprobante con el cliente"))

        // 2. Transferencia YA ACREDITADA
        val dispatchTransferConfirmed = RoutingAndFareCalculator.buildDriverWhatsAppDispatch(
            config = config,
            destination = dest,
            quote = quote,
            customerNote = "Cliente Transferencia",
            productAmount = 500.0,
            paymentMethod = PaymentMethodType.TRANSFER,
            transferBank = TransferBankType.BAC,
            isPaymentPendingOnDelivery = false
        )
        assertTrue(dispatchTransferConfirmed.contains("Ya acreditado por Transferencia BAC"))
        assertTrue(dispatchTransferConfirmed.contains("La tienda ColorShop te pagará tu envío"))

        // 3. POS PENDIENTE
        val dispatchPosPending = RoutingAndFareCalculator.buildDriverWhatsAppDispatch(
            config = config,
            destination = dest,
            quote = quote,
            customerNote = "Cliente POS",
            productAmount = 300.0,
            paymentMethod = PaymentMethodType.POS,
            isPaymentPendingOnDelivery = true
        )
        assertTrue(dispatchPosPending.contains("POS Datáfono PENDIENTE"))
        assertTrue(dispatchPosPending.contains("Cobrar con datáfono POS de la tienda al cliente el total de"))

        // 4. POS YA COBRADO EN TIENDA
        val dispatchPosConfirmed = RoutingAndFareCalculator.buildDriverWhatsAppDispatch(
            config = config,
            destination = dest,
            quote = quote,
            customerNote = "Cliente POS",
            productAmount = 300.0,
            paymentMethod = PaymentMethodType.POS,
            isPaymentPendingOnDelivery = false
        )
        assertTrue(dispatchPosConfirmed.contains("Ya cobrado previamente con POS en tienda"))
        assertTrue(dispatchPosConfirmed.contains("La tienda ColorShop te pagará tu tarifa de envío"))
    }

    @Test
    fun `driver settlement note accurately reflects pending vs confirmed status`() {
        val noteTransferPending = RoutingAndFareCalculator.buildDriverSettlementNote(
            paymentMethod = PaymentMethodType.TRANSFER,
            transferBank = TransferBankType.LAFISE,
            productAmount = 400.0,
            deliveryFee = 55.0,
            currencySymbol = "C$",
            isPaymentPendingOnDelivery = true
        )
        assertTrue(noteTransferPending.contains("Transferencia PENDIENTE (Lafise)"))
        assertTrue(noteTransferPending.contains("455"))
        assertTrue(noteTransferPending.contains("Verificar comprobante"))

        val noteTransferConfirmed = RoutingAndFareCalculator.buildDriverSettlementNote(
            paymentMethod = PaymentMethodType.TRANSFER,
            transferBank = TransferBankType.LAFISE,
            productAmount = 400.0,
            deliveryFee = 55.0,
            currencySymbol = "C$",
            isPaymentPendingOnDelivery = false
        )
        assertTrue(noteTransferConfirmed.contains("Cliente ya pagó a tienda"))

        val notePosPending = RoutingAndFareCalculator.buildDriverSettlementNote(
            paymentMethod = PaymentMethodType.POS,
            transferBank = TransferBankType.BAC,
            productAmount = 200.0,
            deliveryFee = 45.0,
            currencySymbol = "C$",
            isPaymentPendingOnDelivery = true
        )
        assertTrue(notePosPending.contains("POS Datáfono PENDIENTE"))
        assertTrue(notePosPending.contains("Cobrar al cliente C$ 245 con datáfono de la tienda"))

        val notePosConfirmed = RoutingAndFareCalculator.buildDriverSettlementNote(
            paymentMethod = PaymentMethodType.POS,
            transferBank = TransferBankType.BAC,
            productAmount = 200.0,
            deliveryFee = 45.0,
            currencySymbol = "C$",
            isPaymentPendingOnDelivery = false
        )
        assertTrue(notePosConfirmed.contains("Cliente ya pagó con datáfono previamente en tienda"))
    }

    @Test
    fun `saved quote record models pending payment on delivery state`() {
        val recordDefault = SavedQuoteRecord(
            id = "r1",
            timestamp = "10:00 AM",
            customerNote = "Cliente 1"
        )
        org.junit.Assert.assertFalse(recordDefault.isPaymentPendingOnDelivery)

        val recordPending = recordDefault.copy(
            isPaymentPendingOnDelivery = true,
            paymentMethod = PaymentMethodType.TRANSFER
        )
        assertTrue(recordPending.isPaymentPendingOnDelivery)
    }

    @Test
    fun `delivery ui state models pending payment flag correctly`() {
        val state = com.rapiflete.delivery.viewmodel.DeliveryUiState()
        org.junit.Assert.assertFalse(state.isPaymentPendingOnDelivery)

        val pendingTransferState = state.copy(
            selectedPaymentMethod = PaymentMethodType.TRANSFER,
            isPaymentPendingOnDelivery = true
        )
        assertTrue(pendingTransferState.isPaymentPendingOnDelivery)
    }

    @Test
    fun `calculateMixedPaymentSettlement mathematically solves Case A Case B and Case C with clamping`() {
        // Case A: cash collected (400) > delivery fee (100)
        val caseA = calculateMixedPaymentSettlement(productAmount = 500.0, deliveryFee = 100.0, partialTransferAmount = 200.0)
        assertEquals(600.0, caseA.grandTotal, 0.001)
        assertEquals(200.0, caseA.transferAmount, 0.001)
        assertEquals(400.0, caseA.cashToCollect, 0.001)
        assertEquals(100.0, caseA.driverRetainedFromCash, 0.001)
        assertEquals(300.0, caseA.storeOwedByDriver, 0.001)
        assertEquals(0.0, caseA.driverPendingFromStore, 0.001)
        assertTrue(caseA.isDriverFullyPaidByCash)

        // Case B: cash collected (100) == delivery fee (100)
        val caseB = calculateMixedPaymentSettlement(productAmount = 500.0, deliveryFee = 100.0, partialTransferAmount = 500.0)
        assertEquals(600.0, caseB.grandTotal, 0.001)
        assertEquals(500.0, caseB.transferAmount, 0.001)
        assertEquals(100.0, caseB.cashToCollect, 0.001)
        assertEquals(100.0, caseB.driverRetainedFromCash, 0.001)
        assertEquals(0.0, caseB.storeOwedByDriver, 0.001)
        assertEquals(0.0, caseB.driverPendingFromStore, 0.001)
        assertTrue(caseB.isDriverFullyPaidByCash)

        // Case C: cash collected (40) < delivery fee (100)
        val caseC = calculateMixedPaymentSettlement(productAmount = 500.0, deliveryFee = 100.0, partialTransferAmount = 560.0)
        assertEquals(600.0, caseC.grandTotal, 0.001)
        assertEquals(560.0, caseC.transferAmount, 0.001)
        assertEquals(40.0, caseC.cashToCollect, 0.001)
        assertEquals(40.0, caseC.driverRetainedFromCash, 0.001)
        assertEquals(0.0, caseC.storeOwedByDriver, 0.001)
        assertEquals(60.0, caseC.driverPendingFromStore, 0.001)
        org.junit.Assert.assertFalse(caseC.isDriverFullyPaidByCash)

        // Clamping: transfer > grandTotal
        val clampedOver = calculateMixedPaymentSettlement(productAmount = 300.0, deliveryFee = 50.0, partialTransferAmount = 400.0)
        assertEquals(350.0, clampedOver.transferAmount, 0.001)
        assertEquals(0.0, clampedOver.cashToCollect, 0.001)
        assertEquals(0.0, clampedOver.driverRetainedFromCash, 0.001)
        assertEquals(0.0, clampedOver.storeOwedByDriver, 0.001)
        assertEquals(50.0, clampedOver.driverPendingFromStore, 0.001)

        // Clamping: negative transfer
        val clampedNeg = calculateMixedPaymentSettlement(productAmount = 300.0, deliveryFee = 50.0, partialTransferAmount = -50.0)
        assertEquals(0.0, clampedNeg.transferAmount, 0.001)
        assertEquals(350.0, clampedNeg.cashToCollect, 0.001)
    }

    @Test
    fun `saved quote record computed properties correctly handle mixed payment across Case A Case B and Case C`() {
        val baseRecord = SavedQuoteRecord(
            id = "test-mixed",
            timestamp = "10:00",
            customerNote = "Cliente Mixto",
            paymentMethod = PaymentMethodType.MIXED,
            productAmount = 500.0,
            deliveryFee = 100.0,
            totalAmount = 600.0
        )

        // Case A: transfer 200, cash 400 > fee 100
        val recA = baseRecord.copy(partialTransferAmount = 200.0)
        assertEquals(200.0, recA.effectiveTransferAmount, 0.001)
        assertEquals(400.0, recA.effectiveCashToCollect, 0.001)
        assertEquals(100.0, recA.driverCashRetained, 0.001)
        assertEquals(0.0, recA.driverPendingFromStore, 0.001)
        assertEquals(300.0, recA.storeCashOwedByDriver, 0.001)

        // Case B: transfer 500, cash 100 == fee 100
        val recB = baseRecord.copy(partialTransferAmount = 500.0)
        assertEquals(500.0, recB.effectiveTransferAmount, 0.001)
        assertEquals(100.0, recB.effectiveCashToCollect, 0.001)
        assertEquals(100.0, recB.driverCashRetained, 0.001)
        assertEquals(0.0, recB.driverPendingFromStore, 0.001)
        assertEquals(0.0, recB.storeCashOwedByDriver, 0.001)

        // Case C: transfer 560, cash 40 < fee 100
        val recC = baseRecord.copy(partialTransferAmount = 560.0)
        assertEquals(560.0, recC.effectiveTransferAmount, 0.001)
        assertEquals(40.0, recC.effectiveCashToCollect, 0.001)
        assertEquals(40.0, recC.driverCashRetained, 0.001)
        assertEquals(60.0, recC.driverPendingFromStore, 0.001)
        assertEquals(0.0, recC.storeCashOwedByDriver, 0.001)
    }

    @Test
    fun `buildCustomerWhatsAppSummary formats mixed payment with template and fallback breakdown`() {
        val config = StoreAndPricingConfig()
        val dest = FrozenDestination(
            coordinate = GeoCoordinate(12.145678, -86.265432),
            label = "Managua Centro",
            sourceRawText = "Managua Centro",
            capturedAtTime = "10:00"
        )
        val route = RouteResult(
            straightLineKm = 3.0,
            adjustedStraightLineKm = 3.9,
            osrmDrivingKm = 3.5,
            osrmDurationMinutes = 10.0,
            routeGeometry = listOf(config.storeCoordinate, dest.coordinate),
            usedMode = DistanceCalculationMode.OSRM_DRIVING,
            effectiveDistanceKm = 3.5
        )
        val quote = RoutingAndFareCalculator.calculateQuoteBreakdown(
            route = route,
            modeOverride = DistanceCalculationMode.OSRM_DRIVING,
            config = config,
            applyOffHours = false,
            applyHoliday = false,
            applyRainOrDemand = false
        ).copy(customTotalOverride = 100.0) // delivery fee = 100

        // 1. Template: isPaymentPendingOnDelivery = true
        val msgPending = RoutingAndFareCalculator.buildCustomerWhatsAppSummary(
            config = config,
            destination = dest,
            quote = quote,
            customerNote = "Cliente Juan",
            productAmount = 500.0,
            paymentMethod = PaymentMethodType.MIXED,
            transferBank = TransferBankType.BAC,
            partialTransferAmount = 200.0,
            isPaymentPendingOnDelivery = true
        )
        assertTrue(msgPending.contains("Pago Mixto / Parcial: Transferencia (BAC: C$ 200, *pendiente al recibir*) + Efectivo (C$ 400)"))
        assertTrue(msgPending.contains("GRAN TOTAL: C$ 600"))
        assertTrue(msgPending.contains("💳 *Abono por Transferencia (BAC):* -C$ 200"))
        assertTrue(msgPending.contains("💵 *SALDO A PAGAR EN EFECTIVO AL RECIBIR:* C$ 400"))

        // 2. Template: isPaymentPendingOnDelivery = false (acreditada)
        val msgConfirmed = RoutingAndFareCalculator.buildCustomerWhatsAppSummary(
            config = config,
            destination = dest,
            quote = quote,
            customerNote = "Cliente Juan",
            productAmount = 500.0,
            paymentMethod = PaymentMethodType.MIXED,
            transferBank = TransferBankType.BAC,
            partialTransferAmount = 200.0,
            isPaymentPendingOnDelivery = false
        )
        assertTrue(msgConfirmed.contains("Pago Mixto / Parcial: Transferencia (BAC: C$ 200, *acreditada*) + Efectivo al recibir (C$ 400)"))

        // 3. Fallback (empty template)
        val configBlank = config.copy(customerMessageTemplate = "")
        val msgFallback = RoutingAndFareCalculator.buildCustomerWhatsAppSummary(
            config = configBlank,
            destination = dest,
            quote = quote,
            customerNote = "Cliente Juan",
            productAmount = 500.0,
            paymentMethod = PaymentMethodType.MIXED,
            transferBank = TransferBankType.BAC,
            partialTransferAmount = 200.0,
            isPaymentPendingOnDelivery = true
        )
        assertTrue(msgFallback.contains("💳 *Método de pago:* Pago Mixto / Parcial: Transferencia (BAC: C$ 200, *pendiente al recibir*) + Efectivo (C$ 400)"))
        assertTrue(msgFallback.contains("💰 *GRAN TOTAL: C$ 600*"))
        assertTrue(msgFallback.contains("💳 *Abono por Transferencia (BAC):* -C$ 200"))
        assertTrue(msgFallback.contains("💵 *SALDO A PAGAR EN EFECTIVO AL RECIBIR:* C$ 400"))
    }

    @Test
    fun `buildDriverSettlementNote accurately handles mixed payment Case A Case B and Case C`() {
        // Case A: cash 400 > fee 100 -> store owed 300 (pending vs confirmed)
        val noteCaseAPending = RoutingAndFareCalculator.buildDriverSettlementNote(
            paymentMethod = PaymentMethodType.MIXED,
            transferBank = TransferBankType.BAC,
            productAmount = 500.0,
            deliveryFee = 100.0,
            currencySymbol = "C$",
            isPaymentPendingOnDelivery = true,
            partialTransferAmount = 200.0
        )
        assertEquals(
            "🔄 Pago Mixto (BAC PENDIENTE (verificar comprobante): C$ 200 + Efectivo: C$ 400): Cobrar en efectivo C$ 400 al cliente. Te descuentas tu envío completo (C$ 100) y depositas a tienda el restante de C$ 300.",
            noteCaseAPending
        )

        val noteCaseAConfirmed = RoutingAndFareCalculator.buildDriverSettlementNote(
            paymentMethod = PaymentMethodType.MIXED,
            transferBank = TransferBankType.BAC,
            productAmount = 500.0,
            deliveryFee = 100.0,
            currencySymbol = "C$",
            isPaymentPendingOnDelivery = false,
            partialTransferAmount = 200.0
        )
        assertEquals(
            "🔄 Pago Mixto (BAC ya acreditada: C$ 200 + Efectivo: C$ 400): Cobrar en efectivo C$ 400 al cliente. Te descuentas tu envío completo (C$ 100) y depositas a tienda el restante de C$ 300.",
            noteCaseAConfirmed
        )

        // Case B: cash 100 == fee 100 -> store owed 0, pending from store 0
        val noteCaseB = RoutingAndFareCalculator.buildDriverSettlementNote(
            paymentMethod = PaymentMethodType.MIXED,
            transferBank = TransferBankType.LAFISE,
            productAmount = 500.0,
            deliveryFee = 100.0,
            currencySymbol = "C$",
            isPaymentPendingOnDelivery = false,
            partialTransferAmount = 500.0
        )
        assertEquals(
            "🔄 Pago Mixto (Lafise ya acreditada: C$ 500 + Efectivo: C$ 100): Cobrar en efectivo C$ 100 al cliente. Te quedas con ese monto exacto para cubrir tu envío (C$ 100). Cuentas saldadas (Depositar a tienda: C$ 0).",
            noteCaseB
        )

        // Case C: cash 40 < fee 100 -> driver pending from store 60
        val noteCaseC = RoutingAndFareCalculator.buildDriverSettlementNote(
            paymentMethod = PaymentMethodType.MIXED,
            transferBank = TransferBankType.BANPRO,
            productAmount = 500.0,
            deliveryFee = 100.0,
            currencySymbol = "C$",
            isPaymentPendingOnDelivery = false,
            partialTransferAmount = 560.0
        )
        assertEquals(
            "🔄 Pago Mixto (Banpro ya acreditada: C$ 560 + Efectivo: C$ 40): Cobrar en efectivo C$ 40 al cliente y conservarlo como parte de tu envío. La tienda ColorShop te pagará el saldo restante de tu envío (C$ 60).",
            noteCaseC
        )
    }

    @Test
    fun `buildDriverWhatsAppDispatch accurately handles mixed payment across Case A Case B and Case C and fallback`() {
        val config = StoreAndPricingConfig()
        val dest = FrozenDestination(
            coordinate = GeoCoordinate(12.145678, -86.265432),
            label = "Managua Centro",
            sourceRawText = "Managua Centro",
            capturedAtTime = "10:00"
        )
        val route = RouteResult(
            straightLineKm = 3.0,
            adjustedStraightLineKm = 3.9,
            osrmDrivingKm = 3.5,
            osrmDurationMinutes = 10.0,
            routeGeometry = listOf(config.storeCoordinate, dest.coordinate),
            usedMode = DistanceCalculationMode.OSRM_DRIVING,
            effectiveDistanceKm = 3.5
        )
        val quote = RoutingAndFareCalculator.calculateQuoteBreakdown(
            route = route,
            modeOverride = DistanceCalculationMode.OSRM_DRIVING,
            config = config,
            applyOffHours = false,
            applyHoliday = false,
            applyRainOrDemand = false
        ).copy(customTotalOverride = 100.0) // delivery fee = 100

        // Case A: Transfer pending
        val dispatchCaseAPending = RoutingAndFareCalculator.buildDriverWhatsAppDispatch(
            config = config,
            destination = dest,
            quote = quote,
            customerNote = "Cliente Mixto",
            productAmount = 500.0,
            paymentMethod = PaymentMethodType.MIXED,
            transferBank = TransferBankType.BAC,
            isPaymentPendingOnDelivery = true,
            partialTransferAmount = 200.0
        )
        assertTrue(dispatchCaseAPending.contains("• Total a Cobrar: C$ 400 en Efectivo + Verificar Transf. BAC por C$ 200 (Total pedido: C$ 600)"))
        assertTrue(dispatchCaseAPending.contains("• Método de Pago: Pago Mixto (Transf. BAC pendiente + Efectivo)"))
        assertTrue(dispatchCaseAPending.contains("👉 *Liquidación:* Cobras C$ 400 en efectivo al cliente. Te descuentas tu envío completo (C$ 100) y depositas a tienda el restante: *C$ 300*."))

        // Case A: Transfer confirmed
        val dispatchCaseAConfirmed = RoutingAndFareCalculator.buildDriverWhatsAppDispatch(
            config = config,
            destination = dest,
            quote = quote,
            customerNote = "Cliente Mixto",
            productAmount = 500.0,
            paymentMethod = PaymentMethodType.MIXED,
            transferBank = TransferBankType.BAC,
            isPaymentPendingOnDelivery = false,
            partialTransferAmount = 200.0
        )
        assertTrue(dispatchCaseAConfirmed.contains("• Total a Cobrar: C$ 400 EN EFECTIVO (Abonado por Transf. BAC: C$ 200 de C$ 600)"))
        assertTrue(dispatchCaseAConfirmed.contains("• Método de Pago: Pago Mixto (Transf. BAC acreditada + Efectivo)"))
        assertTrue(dispatchCaseAConfirmed.contains("👉 *Liquidación:* Cobras C$ 400 en efectivo al cliente. Te descuentas tu envío completo (C$ 100) y depositas a tienda el restante: *C$ 300*."))

        // Case B: Cash == deliveryFee
        val dispatchCaseB = RoutingAndFareCalculator.buildDriverWhatsAppDispatch(
            config = config,
            destination = dest,
            quote = quote,
            customerNote = "Cliente Mixto",
            productAmount = 500.0,
            paymentMethod = PaymentMethodType.MIXED,
            transferBank = TransferBankType.LAFISE,
            isPaymentPendingOnDelivery = false,
            partialTransferAmount = 500.0
        )
        assertTrue(dispatchCaseB.contains("👉 *Liquidación:* Cobras C$ 100 en efectivo al cliente y te lo quedas para cubrir tu envío (C$ 100). No debes depositar efectivo a tienda (C$ 0)."))

        // Case C: Cash < deliveryFee
        val dispatchCaseC = RoutingAndFareCalculator.buildDriverWhatsAppDispatch(
            config = config,
            destination = dest,
            quote = quote,
            customerNote = "Cliente Mixto",
            productAmount = 500.0,
            paymentMethod = PaymentMethodType.MIXED,
            transferBank = TransferBankType.BANPRO,
            isPaymentPendingOnDelivery = false,
            partialTransferAmount = 560.0
        )
        assertTrue(dispatchCaseC.contains("👉 *Liquidación:* Cobras C$ 40 en efectivo al cliente como parte de tu envío (C$ 100). No depositas nada a tienda y ColorShop te pagará el saldo restante de tu envío: *C$ 60*."))

        // Fallback (empty dispatch template)
        val configBlank = config.copy(driverDispatchTemplate = "")
        val dispatchFallback = RoutingAndFareCalculator.buildDriverWhatsAppDispatch(
            config = configBlank,
            destination = dest,
            quote = quote,
            customerNote = "Cliente Mixto",
            productAmount = 500.0,
            paymentMethod = PaymentMethodType.MIXED,
            transferBank = TransferBankType.BAC,
            isPaymentPendingOnDelivery = true,
            partialTransferAmount = 200.0
        )
        assertTrue(dispatchFallback.contains("• *Cobro al Cliente:* C$ 400 en Efectivo + Verificar Transf. BAC por C$ 200 (Total pedido: C$ 600)"))
        assertTrue(dispatchFallback.contains("👉 *Liquidación:* Cobras C$ 400 en efectivo al cliente. Te descuentas tu envío completo (C$ 100) y depositas a tienda el restante: *C$ 300*."))
    }

    @Test
    fun `calculateCashChange handles NIO and USD at default 36_60 and custom exchange rate`() {
        // 1. NIO exact payment
        val nioExact = calculateCashChange(
            cashToCollectInBase = 500.0,
            paidAmount = 500.0,
            paidCurrency = CashPaymentCurrency.NIO,
            baseCurrencySymbol = "C$",
            exchangeRate = 36.60,
            requestedChangeProvider = ChangeProvider.STORE
        )
        assertTrue(nioExact.isExactPayment)
        assertEquals(0.0, nioExact.changeDueInBase, 0.001)
        assertEquals(ChangeProvider.NONE, nioExact.effectiveChangeProvider)
        assertEquals(0.0, nioExact.storeChangeAdvanceInBase, 0.001)

        // 2. NIO with change provided by STORE
        val nioStoreChange = calculateCashChange(
            cashToCollectInBase = 600.0,
            paidAmount = 1000.0,
            paidCurrency = CashPaymentCurrency.NIO,
            baseCurrencySymbol = "C$",
            exchangeRate = 36.60,
            requestedChangeProvider = ChangeProvider.STORE
        )
        assertTrue(nioStoreChange.hasChangeDue)
        assertEquals(400.0, nioStoreChange.changeDueInBase, 0.001)
        assertEquals(ChangeProvider.STORE, nioStoreChange.effectiveChangeProvider)
        assertEquals(400.0, nioStoreChange.storeChangeAdvanceInBase, 0.001)

        // 3. NIO with change provided by DRIVER
        val nioDriverChange = calculateCashChange(
            cashToCollectInBase = 600.0,
            paidAmount = 1000.0,
            paidCurrency = CashPaymentCurrency.NIO,
            baseCurrencySymbol = "C$",
            exchangeRate = 36.60,
            requestedChangeProvider = ChangeProvider.DRIVER
        )
        assertTrue(nioDriverChange.hasChangeDue)
        assertEquals(400.0, nioDriverChange.changeDueInBase, 0.001)
        assertEquals(ChangeProvider.DRIVER, nioDriverChange.effectiveChangeProvider)
        assertEquals(0.0, nioDriverChange.storeChangeAdvanceInBase, 0.001)

        // 4. USD payment ($20 * 36.60 = C$ 732.00) for C$ 600 -> change C$ 132.00
        val usdDefaultRate = calculateCashChange(
            cashToCollectInBase = 600.0,
            paidAmount = 20.0,
            paidCurrency = CashPaymentCurrency.USD,
            baseCurrencySymbol = "C$",
            exchangeRate = 36.60,
            requestedChangeProvider = ChangeProvider.STORE
        )
        assertTrue(usdDefaultRate.isForeignCurrencyPayment)
        assertEquals(732.0, usdDefaultRate.equivalentPaidInBase, 0.001)
        assertEquals(132.0, usdDefaultRate.changeDueInBase, 0.001)
        assertEquals(132.0, usdDefaultRate.storeChangeAdvanceInBase, 0.001)

        // 5. USD payment with custom rate ($20 * 37.00 = C$ 740.00) -> change C$ 140.00
        val usdCustomRate = calculateCashChange(
            cashToCollectInBase = 600.0,
            paidAmount = 20.0,
            paidCurrency = CashPaymentCurrency.USD,
            baseCurrencySymbol = "C$",
            exchangeRate = 37.00,
            requestedChangeProvider = ChangeProvider.DRIVER
        )
        assertEquals(740.0, usdCustomRate.equivalentPaidInBase, 0.001)
        assertEquals(140.0, usdCustomRate.changeDueInBase, 0.001)
        assertEquals(0.0, usdCustomRate.storeChangeAdvanceInBase, 0.001)

        // 6. Insufficient payment ($10 * 36.60 = C$ 366.00) for C$ 500 -> shortfall C$ 134.00
        val insufficient = calculateCashChange(
            cashToCollectInBase = 500.0,
            paidAmount = 10.0,
            paidCurrency = CashPaymentCurrency.USD,
            baseCurrencySymbol = "C$",
            exchangeRate = 36.60,
            requestedChangeProvider = ChangeProvider.STORE
        )
        assertTrue(insufficient.isInsufficient)
        assertEquals(134.0, insufficient.shortfallInBase, 0.001)
        assertEquals(0.0, insufficient.changeDueInBase, 0.001)
        assertEquals(0.0, insufficient.storeChangeAdvanceInBase, 0.001)
    }

    @Test
    fun `saved quote record accounting includes storeChangeAdvance for CASH and MIXED`() {
        // CASH with merchandise (500) + fee (100), customer pays $20 (732) -> store gives 132 change to driver
        val cashStoreAdvance = SavedQuoteRecord(
            id = "cash-adv",
            timestamp = "10:00 AM",
            customerNote = "Cliente USD",
            paymentMethod = PaymentMethodType.CASH,
            productAmount = 500.0,
            deliveryFee = 100.0,
            totalAmount = 600.0,
            cashPaidAmount = 20.0,
            cashPaidCurrency = CashPaymentCurrency.USD,
            exchangeRateUsed = 36.60,
            changeProvider = ChangeProvider.STORE,
            changeAmount = 132.0,
            storeChangeAdvance = 132.0
        )
        assertEquals(100.0, cashStoreAdvance.driverCashRetained, 0.001)
        assertEquals(0.0, cashStoreAdvance.driverPendingFromStore, 0.001)
        // Driver owes store 500 (merchandise) + 132 (change advance) = 632
        assertEquals(632.0, cashStoreAdvance.storeCashOwedByDriver, 0.001)

        // CASH without merchandise (0) + fee (100), customer pays C$ 500 -> store gives 400 change to driver
        val cashOnlyDeliveryStoreAdvance = cashStoreAdvance.copy(
            productAmount = 0.0,
            totalAmount = 100.0,
            cashPaidAmount = 500.0,
            cashPaidCurrency = CashPaymentCurrency.NIO,
            changeAmount = 400.0,
            storeChangeAdvance = 400.0
        )
        assertEquals(100.0, cashOnlyDeliveryStoreAdvance.driverCashRetained, 0.001)
        assertEquals(400.0, cashOnlyDeliveryStoreAdvance.storeCashOwedByDriver, 0.001)

        // CASH when driver provides change -> storeChangeAdvance is 0
        val cashDriverChange = cashStoreAdvance.copy(
            changeProvider = ChangeProvider.DRIVER,
            storeChangeAdvance = 132.0 // even if stored, effectiveStoreChangeAdvance must be 0
        )
        assertEquals(0.0, cashDriverChange.effectiveStoreChangeAdvance, 0.001)
        assertEquals(500.0, cashDriverChange.storeCashOwedByDriver, 0.001)

        // MIXED Case C with store change advance: cash to collect = 40, fee = 100, store gives 60 change advance -> total cash 100 covers fee!
        val mixedCaseCAdvance = SavedQuoteRecord(
            id = "mixed-adv",
            timestamp = "10:15 AM",
            customerNote = "Cliente Mixto Cambio",
            paymentMethod = PaymentMethodType.MIXED,
            productAmount = 500.0,
            deliveryFee = 100.0,
            totalAmount = 600.0,
            partialTransferAmount = 560.0,
            partialCashAmount = 40.0,
            cashPaidAmount = 100.0,
            cashPaidCurrency = CashPaymentCurrency.NIO,
            changeProvider = ChangeProvider.STORE,
            changeAmount = 60.0,
            storeChangeAdvance = 60.0
        )
        assertEquals(100.0, mixedCaseCAdvance.driverCashRetained, 0.001)
        assertEquals(0.0, mixedCaseCAdvance.driverPendingFromStore, 0.001)
        assertEquals(0.0, mixedCaseCAdvance.storeCashOwedByDriver, 0.001)
    }

    @Test
    fun `messages and settlement notes include NIO and USD change and handle legacy templates`() {
        val config = StoreAndPricingConfig(usdExchangeRate = 36.60)
        val dest = FrozenDestination(
            coordinate = GeoCoordinate(12.145678, -86.265432),
            label = "Managua Centro",
            sourceRawText = "Managua Centro",
            capturedAtTime = "10:00"
        )
        val route = RouteResult(
            straightLineKm = 3.0,
            adjustedStraightLineKm = 3.9,
            osrmDrivingKm = 3.5,
            osrmDurationMinutes = 10.0,
            routeGeometry = listOf(config.storeCoordinate, dest.coordinate),
            usedMode = DistanceCalculationMode.OSRM_DRIVING,
            effectiveDistanceKm = 3.5
        )
        val quote = RoutingAndFareCalculator.calculateQuoteBreakdown(
            route = route,
            modeOverride = DistanceCalculationMode.OSRM_DRIVING,
            config = config,
            applyOffHours = false,
            applyHoliday = false,
            applyRainOrDemand = false
        ).copy(customTotalOverride = 100.0) // fee 100, total with 500 prod = 600

        // 1. Driver dispatch with USD $20 payment and STORE change
        val driverMsgUsdStore = RoutingAndFareCalculator.buildDriverWhatsAppDispatch(
            config = config,
            destination = dest,
            quote = quote,
            customerNote = "Cliente Dólar",
            productAmount = 500.0,
            paymentMethod = PaymentMethodType.CASH,
            cashPaidAmount = 20.0,
            cashPaidCurrency = CashPaymentCurrency.USD,
            changeProvider = ChangeProvider.STORE
        )
        assertTrue(driverMsgUsdStore.contains("$ 20 (equiv. C$ 732 al T/C 36.60)"))
        assertTrue(driverMsgUsdStore.contains("Entregar cambio: *C$ 132*"))
        assertTrue(driverMsgUsdStore.contains("Tienda entrega C$ 132 de cambio al motorizado"))
        assertTrue(driverMsgUsdStore.contains("Depositar/liquidar a tienda: *C$ 632*"))

        // 2. Driver dispatch with NIO C$ 1000 payment and DRIVER change
        val driverMsgNioDriver = RoutingAndFareCalculator.buildDriverWhatsAppDispatch(
            config = config,
            destination = dest,
            quote = quote,
            customerNote = "Cliente Córdobas",
            productAmount = 500.0,
            paymentMethod = PaymentMethodType.CASH,
            cashPaidAmount = 1000.0,
            cashPaidCurrency = CashPaymentCurrency.NIO,
            changeProvider = ChangeProvider.DRIVER
        )
        assertTrue(driverMsgNioDriver.contains("Cliente paga con C$ 1000 → Entregar cambio: *C$ 400* (🛵 Cambio lo pone el motorizado)"))
        assertTrue(driverMsgNioDriver.contains("Depositar/liquidar a tienda por mercadería: *C$ 500*"))

        // 3. Legacy saved templates WITHOUT {cambio_cliente} tag still receive the change line
        val legacyConfig = config.copy(
            customerMessageTemplate = "Cliente: {cliente}\nTotal: {total}\n⏰ *Horarios de atención:* {horarios_atencion}",
            driverDispatchTemplate = "Cliente: {cliente}\nTotal: {total}\n👉 *Liquidación:* {liquidacion_motorizado}"
        )
        val legacyCustomerMsg = RoutingAndFareCalculator.buildCustomerWhatsAppSummary(
            config = legacyConfig,
            destination = dest,
            quote = quote,
            customerNote = "María",
            productAmount = 500.0,
            paymentMethod = PaymentMethodType.CASH,
            cashPaidAmount = 20.0,
            cashPaidCurrency = CashPaymentCurrency.USD,
            changeProvider = ChangeProvider.STORE
        )
        assertTrue(legacyCustomerMsg.contains("💵 *Pago y cambio:* Paga con $ 20 (equiv. C$ 732 al T/C 36.60) • Cambio a recibir: C$ 132"))
        // Customer message must NOT expose internal store/driver split
        assertTrue(!legacyCustomerMsg.contains("Tienda entrega", ignoreCase = true))
        assertTrue(!legacyCustomerMsg.contains("lo pone el motorizado", ignoreCase = true))

        val legacyDriverMsg = RoutingAndFareCalculator.buildDriverWhatsAppDispatch(
            config = legacyConfig,
            destination = dest,
            quote = quote,
            customerNote = "María",
            productAmount = 500.0,
            paymentMethod = PaymentMethodType.CASH,
            cashPaidAmount = 20.0,
            cashPaidCurrency = CashPaymentCurrency.USD,
            changeProvider = ChangeProvider.STORE
        )
        assertTrue(legacyDriverMsg.contains("• *Pago y Cambio:* Cliente paga con $ 20 (equiv. C$ 732 al T/C 36.60) → Entregar cambio: *C$ 132*"))

        // 4. Settlement note with store change advance
        val settlementNote = RoutingAndFareCalculator.buildDriverSettlementNote(
            paymentMethod = PaymentMethodType.CASH,
            transferBank = TransferBankType.BAC,
            productAmount = 500.0,
            deliveryFee = 100.0,
            currencySymbol = "C$",
            cashPaidAmount = 20.0,
            cashPaidCurrency = CashPaymentCurrency.USD,
            usdExchangeRate = 36.60,
            changeProvider = ChangeProvider.STORE
        )
        assertTrue(settlementNote.contains("depositas a tienda C$ 632 (Mercadería C$ 500 + Cambio tienda C$ 132)"))
    }

    @Test
    fun `defaultCatalogProducts includes all ColorShop catalog prices without delivery`() {
        val catalog = defaultCatalogProducts()
        assertEquals(7, catalog.size)
        val expected = listOf(
            "Lentes" to 400.0,
            "Lentes" to 500.0,
            "Solución" to 320.0,
            "Kit" to 700.0,
            "Kit" to 800.0,
            "Lágrimas" to 150.0,
            "Estuche viaje" to 120.0
        )
        expected.forEachIndexed { idx, (name, price) ->
            assertEquals(name, catalog[idx].name)
            assertEquals(price, catalog[idx].price, 0.001)
        }
    }

    @Test
    fun `suggestQuickCashTenderAmounts adapts dynamically to realistic NIO and USD totals`() {
        // Estuche 120 + envio 50 = 170 NIO -> [200, 500, 1000, 1500, 2000]
        assertEquals(
            listOf(200.0, 500.0, 1000.0, 1500.0, 2000.0),
            RoutingAndFareCalculator.suggestQuickCashTenderAmounts(170.0, CashPaymentCurrency.NIO, "C$", 36.60)
        )
        // Lentes 400 + envio 60 = 460 NIO -> [500, 1000, 1500, 2000]
        assertEquals(
            listOf(500.0, 1000.0, 1500.0, 2000.0),
            RoutingAndFareCalculator.suggestQuickCashTenderAmounts(460.0, CashPaymentCurrency.NIO, "C$", 36.60)
        )
        // Lentes 500 + envio 60 = 560 NIO -> [600, 1000, 1500, 2000]
        assertEquals(
            listOf(600.0, 1000.0, 1500.0, 2000.0),
            RoutingAndFareCalculator.suggestQuickCashTenderAmounts(560.0, CashPaymentCurrency.NIO, "C$", 36.60)
        )
        // Kit 800 + envio 80 = 880 NIO -> [900, 1000, 1500, 2000]
        assertEquals(
            listOf(900.0, 1000.0, 1500.0, 2000.0),
            RoutingAndFareCalculator.suggestQuickCashTenderAmounts(880.0, CashPaymentCurrency.NIO, "C$", 36.60)
        )
        // 460 NIO in USD @ 36.60 (~12.57 USD) -> [20, 30, 40, 50, 100]
        assertEquals(
            listOf(20.0, 30.0, 40.0, 50.0, 100.0),
            RoutingAndFareCalculator.suggestQuickCashTenderAmounts(460.0, CashPaymentCurrency.USD, "C$", 36.60)
        )
        // 880 NIO in USD @ 36.60 (~24.04 USD) -> [30, 40, 50, 100]
        assertEquals(
            listOf(30.0, 40.0, 50.0, 100.0),
            RoutingAndFareCalculator.suggestQuickCashTenderAmounts(880.0, CashPaymentCurrency.USD, "C$", 36.60)
        )
    }

    @Test
    fun `calculateCashChange handles mixed NIO and USD cash payments accurately`() {
        // 1. Exact split: $20 (732) + C$ 128 = C$ 860
        val exactSplit = calculateCashChange(
            cashToCollectInBase = 860.0,
            paidAmount = 0.0,
            paidCurrency = CashPaymentCurrency.MIXED_NIO_USD,
            baseCurrencySymbol = "C$",
            exchangeRate = 36.60,
            requestedChangeProvider = ChangeProvider.STORE,
            paidNioAmount = 128.0,
            paidUsdAmount = 20.0
        )
        assertTrue(exactSplit.isMixedCurrencyPayment)
        assertTrue(exactSplit.isExactPayment)
        assertEquals(860.0, exactSplit.equivalentPaidInBase, 0.001)
        assertEquals(0.0, exactSplit.changeDueInBase, 0.001)
        assertEquals(ChangeProvider.NONE, exactSplit.effectiveChangeProvider)

        // 2. Split with STORE change: $20 (732) + C$ 200 = C$ 932 -> change C$ 72 (STORE)
        val storeChangeSplit = calculateCashChange(
            cashToCollectInBase = 860.0,
            paidAmount = 0.0,
            paidCurrency = CashPaymentCurrency.MIXED_NIO_USD,
            baseCurrencySymbol = "C$",
            exchangeRate = 36.60,
            requestedChangeProvider = ChangeProvider.STORE,
            paidNioAmount = 200.0,
            paidUsdAmount = 20.0
        )
        assertTrue(storeChangeSplit.hasChangeDue)
        assertEquals(932.0, storeChangeSplit.equivalentPaidInBase, 0.001)
        assertEquals(72.0, storeChangeSplit.changeDueInBase, 0.001)
        assertEquals(72.0, storeChangeSplit.storeChangeAdvanceInBase, 0.001)

        // 3. Split with DRIVER change -> storeChangeAdvance = 0
        val driverChangeSplit = calculateCashChange(
            cashToCollectInBase = 860.0,
            paidAmount = 0.0,
            paidCurrency = CashPaymentCurrency.MIXED_NIO_USD,
            baseCurrencySymbol = "C$",
            exchangeRate = 36.60,
            requestedChangeProvider = ChangeProvider.DRIVER,
            paidNioAmount = 200.0,
            paidUsdAmount = 20.0
        )
        assertEquals(72.0, driverChangeSplit.changeDueInBase, 0.001)
        assertEquals(0.0, driverChangeSplit.storeChangeAdvanceInBase, 0.001)

        // 4. Insufficient split: $10 (366) + C$ 100 = C$ 466 < C$ 860 -> shortfall C$ 394
        val insufficientSplit = calculateCashChange(
            cashToCollectInBase = 860.0,
            paidAmount = 0.0,
            paidCurrency = CashPaymentCurrency.MIXED_NIO_USD,
            baseCurrencySymbol = "C$",
            exchangeRate = 36.60,
            requestedChangeProvider = ChangeProvider.STORE,
            paidNioAmount = 100.0,
            paidUsdAmount = 10.0
        )
        assertTrue(insufficientSplit.isInsufficient)
        assertEquals(394.0, insufficientSplit.shortfallInBase, 0.001)
    }

    @Test
    fun `calculateCourierCashCurrencySummary separates NIO and USD held by couriers accurately`() {
        val recNioOnly = SavedQuoteRecord(
            id = "r-nio",
            timestamp = "09:00 AM",
            customerNote = "Cliente NIO",
            courierName = "Walter",
            paymentMethod = PaymentMethodType.CASH,
            productAmount = 400.0,
            deliveryFee = 60.0,
            totalAmount = 460.0,
            cashPaidAmount = 500.0,
            cashPaidCurrency = CashPaymentCurrency.NIO,
            exchangeRateUsed = 36.60,
            changeProvider = ChangeProvider.STORE,
            changeAmount = 40.0,
            storeChangeAdvance = 40.0
        )
        // Walter receives C$ 500 (includes store C$ 40 change given back to customer -> net NIO held = 500; store owed = 400 + 40 = 440)

        val recUsdDriverChange = SavedQuoteRecord(
            id = "r-usd-drv",
            timestamp = "10:00 AM",
            customerNote = "Cliente USD",
            courierName = "Walter",
            paymentMethod = PaymentMethodType.CASH,
            productAmount = 500.0,
            deliveryFee = 100.0,
            totalAmount = 600.0,
            cashPaidAmount = 20.0,
            cashPaidCurrency = CashPaymentCurrency.USD,
            exchangeRateUsed = 36.60,
            changeProvider = ChangeProvider.DRIVER,
            changeAmount = 132.0,
            storeChangeAdvance = 0.0
        )
        // Walter receives $20 and gives C$ 132 change from his own NIO pocket -> net NIO -132, net USD +20, store owed 500

        val recMixedSplitStore = SavedQuoteRecord(
            id = "r-split",
            timestamp = "11:00 AM",
            customerNote = "Cliente Mixto C$+$",
            courierName = "Walter",
            paymentMethod = PaymentMethodType.MIXED,
            productAmount = 700.0,
            deliveryFee = 100.0,
            totalAmount = 800.0,
            partialTransferAmount = 200.0,
            partialCashAmount = 600.0,
            cashPaidAmount = 932.0,
            cashPaidCurrency = CashPaymentCurrency.MIXED_NIO_USD,
            exchangeRateUsed = 36.60,
            changeProvider = ChangeProvider.STORE,
            changeAmount = 332.0,
            storeChangeAdvance = 332.0,
            cashPaidNioAmount = 200.0,
            cashPaidUsdAmount = 20.0
        )
        // Walter receives $20 + C$ 200 (store gave 332 change -> net NIO +200, net USD +20; store owed = (600 + 332) - 100 = 832)

        val recTransfer = SavedQuoteRecord(
            id = "r-tr",
            timestamp = "12:00 PM",
            customerNote = "Transferencia",
            courierName = "Walter",
            paymentMethod = PaymentMethodType.TRANSFER,
            productAmount = 320.0,
            deliveryFee = 50.0,
            totalAmount = 370.0
        )

        val recCancelled = recNioOnly.copy(
            id = "r-cancel",
            orderStatus = OrderStatus.CANCELADO
        )

        val summary = calculateCourierCashCurrencySummary(
            listOf(recNioOnly, recUsdDriverChange, recMixedSplitStore, recTransfer, recCancelled),
            fallbackExchangeRate = 36.60
        )

        assertEquals(3, summary.activeCashOrderCount)
        // NIO: 500 - 132 + 200 = 568
        assertEquals(568.0, summary.totalNioInHand, 0.001)
        // USD: 0 + 20 + 20 = 40
        assertEquals(40.0, summary.totalUsdInHand, 0.001)
        // USD equiv in NIO: 40 * 36.60 = 1464
        assertEquals(1464.0, summary.totalUsdEquivalentInNio, 0.001)
        // Store change advance: 40 + 0 + 332 = 372
        assertEquals(372.0, summary.totalStoreChangeAdvance, 0.001)
        // Driver retained: 60 + 100 + 100 = 260
        assertEquals(260.0, summary.totalDriverCashRetained, 0.001)
        // Store owed: 440 + 500 + 832 = 1772
        assertEquals(1772.0, summary.totalStoreCashOwedByDriver, 0.001)
    }

    @Test
    fun `messages and settlement notes format mixed NIO and USD cash payments clearly`() {
        val config = StoreAndPricingConfig(usdExchangeRate = 36.60)
        val dest = FrozenDestination(
            coordinate = GeoCoordinate(12.145678, -86.265432),
            label = "Managua Centro",
            sourceRawText = "Managua Centro",
            capturedAtTime = "10:00"
        )
        val route = RouteResult(
            straightLineKm = 3.0,
            adjustedStraightLineKm = 3.9,
            osrmDrivingKm = 3.5,
            osrmDurationMinutes = 10.0,
            routeGeometry = listOf(config.storeCoordinate, dest.coordinate),
            usedMode = DistanceCalculationMode.OSRM_DRIVING,
            effectiveDistanceKm = 3.5
        )
        val quote = RoutingAndFareCalculator.calculateQuoteBreakdown(
            route = route,
            modeOverride = DistanceCalculationMode.OSRM_DRIVING,
            config = config,
            applyOffHours = false,
            applyHoliday = false,
            applyRainOrDemand = false
        ).copy(customTotalOverride = 60.0) // 800 prod + 60 fee = 860

        val driverMsg = RoutingAndFareCalculator.buildDriverWhatsAppDispatch(
            config = config,
            destination = dest,
            quote = quote,
            customerNote = "Cliente Mixto C$+$",
            productAmount = 800.0,
            paymentMethod = PaymentMethodType.CASH,
            cashPaidAmount = 0.0,
            cashPaidCurrency = CashPaymentCurrency.MIXED_NIO_USD,
            changeProvider = ChangeProvider.STORE,
            cashPaidNioAmount = 200.0,
            cashPaidUsdAmount = 20.0
        )
        assertTrue(driverMsg.contains("$ 20 (equiv. C$ 732) + C$ 200 = C$ 932 al T/C 36.60"))
        assertTrue(driverMsg.contains("Entregar cambio: *C$ 72*"))
        assertTrue(driverMsg.contains("Depositar/liquidar a tienda: *C$ 872*"))

        val customerMsg = RoutingAndFareCalculator.buildCustomerWhatsAppSummary(
            config = config,
            destination = dest,
            quote = quote,
            customerNote = "Cliente Mixto C$+$",
            productAmount = 800.0,
            paymentMethod = PaymentMethodType.CASH,
            cashPaidAmount = 0.0,
            cashPaidCurrency = CashPaymentCurrency.MIXED_NIO_USD,
            changeProvider = ChangeProvider.STORE,
            cashPaidNioAmount = 200.0,
            cashPaidUsdAmount = 20.0
        )
        assertTrue(customerMsg.contains("$ 20 (equiv. C$ 732) + C$ 200 = C$ 932 al T/C 36.60"))
        assertTrue(customerMsg.contains("Cambio a recibir: C$ 72"))

        val settlementNote = RoutingAndFareCalculator.buildDriverSettlementNote(
            paymentMethod = PaymentMethodType.CASH,
            transferBank = TransferBankType.BAC,
            productAmount = 800.0,
            deliveryFee = 60.0,
            currencySymbol = "C$",
            cashPaidAmount = 0.0,
            cashPaidCurrency = CashPaymentCurrency.MIXED_NIO_USD,
            usdExchangeRate = 36.60,
            changeProvider = ChangeProvider.STORE,
            cashPaidNioAmount = 200.0,
            cashPaidUsdAmount = 20.0
        )
        assertTrue(settlementNote.contains("$ 20 (equiv. C$ 732) + C$ 200 = C$ 932 al T/C 36.60"))
        assertTrue(settlementNote.contains("depositas a tienda C$ 872"))
    }

    @Test
    fun `payment lines permutation 1 - USD transfer plus NIO cash remainder`() {
        // Total = 500 prod + 100 fee = 600 C$. Transfer USD 10 (@36.60 = 366 C$) + Cash C$ 234.
        val lines = listOf(
            PaymentLine(
                id = "l1",
                method = PaymentLineMethod.TRANSFER,
                currency = LineCurrency.USD,
                amountInLineCurrency = 10.0,
                bank = TransferBankType.BAC
            ),
            PaymentLine(
                id = "l2",
                method = PaymentLineMethod.CASH,
                currency = LineCurrency.NIO,
                amountInLineCurrency = 234.0
            )
        )
        val summary = calculatePaymentLinesSummary(
            lines = lines,
            productAmount = 500.0,
            deliveryFee = 100.0,
            baseCurrencySymbol = "C$",
            exchangeRate = 36.60
        )

        assertTrue(summary.isBalanced)
        assertEquals(600.0, summary.totalAppliedBase, 0.01)
        assertEquals(366.0, summary.totalTransferBase, 0.01)
        assertEquals(234.0, summary.totalCashToCollectBase, 0.01)
        assertEquals(100.0, summary.driverCashRetained, 0.01)
        assertEquals(134.0, summary.storeCashOwedByDriver, 0.01)
        assertEquals(0.0, summary.driverPendingFromStore, 0.01)
        assertTrue(summary.isDriverFullyPaidByCash)
        assertEquals(PaymentMethodType.MIXED, summary.derivedPaymentMethod)
    }

    @Test
    fun `payment lines permutation 2 - NIO transfer plus USD cash with store vs driver change`() {
        // Total = 400 prod + 66 fee = 466 C$. Transfer C$ 100 + Cash USD 10 (366 C$), client pays $20 bill (732 C$, change = 366 C$).
        val baseLines = listOf(
            PaymentLine(
                id = "l1",
                method = PaymentLineMethod.TRANSFER,
                currency = LineCurrency.NIO,
                amountInLineCurrency = 100.0,
                bank = TransferBankType.LAFISE
            ),
            PaymentLine(
                id = "l2",
                method = PaymentLineMethod.CASH,
                currency = LineCurrency.USD,
                amountInLineCurrency = 10.0,
                cashTenderedInLineCurrency = 20.0,
                changeProvider = ChangeProvider.STORE
            )
        )
        val storeChangeSummary = calculatePaymentLinesSummary(
            lines = baseLines,
            productAmount = 400.0,
            deliveryFee = 66.0,
            baseCurrencySymbol = "C$",
            exchangeRate = 36.60
        )
        assertTrue(storeChangeSummary.isBalanced)
        assertEquals(366.0, storeChangeSummary.totalChangeDueBase, 0.01)
        assertEquals(366.0, storeChangeSummary.totalStoreChangeAdvanceBase, 0.01)
        assertEquals(20.0, storeChangeSummary.totalCashUsdHeld, 0.01)
        assertEquals(66.0, storeChangeSummary.driverCashRetained, 0.01)
        // Store cash owed = (366 + 366) - 66 = 666 C$
        assertEquals(666.0, storeChangeSummary.storeCashOwedByDriver, 0.01)

        val driverChangeSummary = calculatePaymentLinesSummary(
            lines = listOf(baseLines[0], baseLines[1].copy(changeProvider = ChangeProvider.DRIVER)),
            productAmount = 400.0,
            deliveryFee = 66.0,
            baseCurrencySymbol = "C$",
            exchangeRate = 36.60
        )
        assertEquals(0.0, driverChangeSummary.totalStoreChangeAdvanceBase, 0.01)
        assertEquals(366.0, driverChangeSummary.driverSelfChangeInNio, 0.01)
        assertEquals(300.0, driverChangeSummary.storeCashOwedByDriver, 0.01)
    }

    @Test
    fun `payment lines permutation 3 - NIO cash plus USD cash blocks`() {
        // Total = 466 C$ paid with C$ 100 + $10 (@36.60 = 366 C$)
        val lines = listOf(
            PaymentLine(id = "c1", method = PaymentLineMethod.CASH, currency = LineCurrency.NIO, amountInLineCurrency = 100.0),
            PaymentLine(id = "c2", method = PaymentLineMethod.CASH, currency = LineCurrency.USD, amountInLineCurrency = 10.0)
        )
        val summary = calculatePaymentLinesSummary(
            lines = lines,
            productAmount = 400.0,
            deliveryFee = 66.0,
            baseCurrencySymbol = "C$",
            exchangeRate = 36.60
        )
        assertTrue(summary.isBalanced)
        assertEquals(100.0, summary.totalCashNioHeld, 0.01)
        assertEquals(10.0, summary.totalCashUsdHeld, 0.01)
        assertEquals(CashPaymentCurrency.MIXED_NIO_USD, summary.derivedCashCurrency)
        assertEquals(PaymentMethodType.CASH, summary.derivedPaymentMethod)
        assertEquals(66.0, summary.driverCashRetained, 0.01)
        assertEquals(400.0, summary.storeCashOwedByDriver, 0.01)
    }

    @Test
    fun `payment lines permutation 4 - POS plus partial NIO cash less than delivery fee`() {
        // Total = 500 prod + 100 fee = 600 C$. POS = 560 C$, Cash = 40 C$ (less than 100 fee).
        val lines = listOf(
            PaymentLine(id = "p1", method = PaymentLineMethod.POS, currency = LineCurrency.NIO, amountInLineCurrency = 560.0),
            PaymentLine(id = "c1", method = PaymentLineMethod.CASH, currency = LineCurrency.NIO, amountInLineCurrency = 40.0)
        )
        val summary = calculatePaymentLinesSummary(
            lines = lines,
            productAmount = 500.0,
            deliveryFee = 100.0,
            baseCurrencySymbol = "C$",
            exchangeRate = 36.60
        )
        assertTrue(summary.isBalanced)
        assertEquals(560.0, summary.totalPosBase, 0.01)
        assertEquals(40.0, summary.driverCashRetained, 0.01)
        assertEquals(0.0, summary.storeCashOwedByDriver, 0.01)
        assertEquals(60.0, summary.driverPendingFromStore, 0.01)
        assertTrue(!summary.isDriverFullyPaidByCash)
        assertEquals(PaymentMethodType.MIXED, summary.derivedPaymentMethod)
    }

    @Test
    fun `saved quote record delegates settlement and currency totals to paymentLines when present`() {
        val lines = listOf(
            PaymentLine(id = "t1", method = PaymentLineMethod.TRANSFER, currency = LineCurrency.USD, amountInLineCurrency = 10.0, bank = TransferBankType.BAC),
            PaymentLine(id = "c1", method = PaymentLineMethod.CASH, currency = LineCurrency.NIO, amountInLineCurrency = 234.0)
        )
        val record = SavedQuoteRecord(
            id = "rec_blocks_1",
            dateIso = "2026-12-12",
            timestamp = "02:00 PM",
            customerNote = "Cliente Bloques",
            courierId = "c_walter",
            courierName = "Walter",
            paymentMethod = PaymentMethodType.MIXED,
            productAmount = 500.0,
            deliveryFee = 100.0,
            totalAmount = 600.0,
            currencySymbol = "C$",
            exchangeRateUsed = 36.60,
            paymentLines = lines
        )

        assertEquals(366.0, record.effectiveTransferAmount, 0.01)
        assertEquals(234.0, record.effectiveCashToCollect, 0.01)
        assertEquals(100.0, record.driverCashRetained, 0.01)
        assertEquals(134.0, record.storeCashOwedByDriver, 0.01)
        assertEquals(0.0, record.driverPendingFromStore, 0.01)

        val courierSummary = calculateCourierCashCurrencySummary(listOf(record), fallbackExchangeRate = 36.60)
        assertEquals(1, courierSummary.activeCashOrderCount)
        assertEquals(234.0, courierSummary.totalNioInHand, 0.01)
        assertEquals(0.0, courierSummary.totalUsdInHand, 0.01)
        assertEquals(100.0, courierSummary.totalDriverCashRetained, 0.01)
        assertEquals(134.0, courierSummary.totalStoreCashOwedByDriver, 0.01)
    }
}
