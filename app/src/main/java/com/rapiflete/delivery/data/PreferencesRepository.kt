package com.rapiflete.delivery.data

import android.content.Context
import android.content.SharedPreferences
import com.rapiflete.delivery.model.ActiveSession
import com.rapiflete.delivery.model.CashPaymentCurrency
import com.rapiflete.delivery.model.CatalogProductPreset
import com.rapiflete.delivery.model.ChangeProvider
import com.rapiflete.delivery.model.CourierDriver
import com.rapiflete.delivery.model.CourierStatus
import com.rapiflete.delivery.model.DistanceCalculationMode
import com.rapiflete.delivery.model.LineCurrency
import com.rapiflete.delivery.model.OrderComment
import com.rapiflete.delivery.model.OrderStatus
import com.rapiflete.delivery.model.PaymentLine
import com.rapiflete.delivery.model.PaymentLineMethod
import com.rapiflete.delivery.model.PaymentMethodType
import com.rapiflete.delivery.model.RoundingMode
import com.rapiflete.delivery.model.SavedQuoteRecord
import com.rapiflete.delivery.model.ShareOutputFormat
import com.rapiflete.delivery.model.SpecialZoneRule
import com.rapiflete.delivery.model.StaffMember
import com.rapiflete.delivery.model.StoreAndPricingConfig
import com.rapiflete.delivery.model.SurchargeType
import com.rapiflete.delivery.model.TransferBankType
import com.rapiflete.delivery.model.UserRole
import com.rapiflete.delivery.model.defaultCatalogProducts
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

class PreferencesRepository(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("colorshop_delivery_prefs", Context.MODE_PRIVATE)

    fun loadConfig(): StoreAndPricingConfig {
        val defaults = StoreAndPricingConfig()
        val modeName = prefs.getString("defaultCalculationMode", defaults.defaultCalculationMode.name)
        val roundingName = prefs.getString("roundingMode", defaults.roundingMode.name)
        val offType = prefs.getString("offHoursSurchargeType", defaults.offHoursSurchargeType.name)
        val holType = prefs.getString("holidaySurchargeType", defaults.holidaySurchargeType.name)
        val rainType = prefs.getString("rainOrHighDemandSurchargeType", defaults.rainOrHighDemandSurchargeType.name)
        val shareFmtName = prefs.getString("defaultShareFormat", defaults.defaultShareFormat.name)

        return StoreAndPricingConfig(
            storeName = prefs.getString("storeName", defaults.storeName) ?: defaults.storeName,
            storePlusCode = prefs.getString("storePlusCode", defaults.storePlusCode) ?: defaults.storePlusCode,
            storeMapsUrl = prefs.getString("storeMapsUrl", defaults.storeMapsUrl) ?: defaults.storeMapsUrl,
            storeLat = prefs.getString("storeLat", defaults.storeLat.toString())?.toDoubleOrNull() ?: defaults.storeLat,
            storeLng = prefs.getString("storeLng", defaults.storeLng.toString())?.toDoubleOrNull() ?: defaults.storeLng,
            currencySymbol = prefs.getString("currencySymbol", defaults.currencySymbol) ?: defaults.currencySymbol,
            usdExchangeRate = prefs.getString("usdExchangeRate", defaults.usdExchangeRate.toString())?.toDoubleOrNull()?.takeIf { it > 0.0 } ?: defaults.usdExchangeRate,
            minimumFare = prefs.getString("minimumFare", defaults.minimumFare.toString())?.toDoubleOrNull() ?: defaults.minimumFare,
            includedKmInMinimum = prefs.getString("includedKmInMinimum", defaults.includedKmInMinimum.toString())?.toDoubleOrNull() ?: defaults.includedKmInMinimum,
            costPerExtraKm = prefs.getString("costPerExtraKm", defaults.costPerExtraKm.toString())?.toDoubleOrNull() ?: defaults.costPerExtraKm,
            defaultCalculationMode = runCatching { DistanceCalculationMode.valueOf(modeName!!) }.getOrDefault(defaults.defaultCalculationMode),
            straightLineFactor = prefs.getString("straightLineFactor", defaults.straightLineFactor.toString())?.toDoubleOrNull() ?: defaults.straightLineFactor,
            businessStartHour = prefs.getInt("businessStartHour", defaults.businessStartHour),
            businessEndHour = prefs.getInt("businessEndHour", defaults.businessEndHour),
            weekdayOpenText = prefs.getString("weekdayOpenText", defaults.weekdayOpenText) ?: defaults.weekdayOpenText,
            weekdayCloseText = prefs.getString("weekdayCloseText", defaults.weekdayCloseText) ?: defaults.weekdayCloseText,
            saturdayEnabled = prefs.getBoolean("saturdayEnabled", defaults.saturdayEnabled),
            saturdayOpenText = prefs.getString("saturdayOpenText", defaults.saturdayOpenText) ?: defaults.saturdayOpenText,
            saturdayCloseText = prefs.getString("saturdayCloseText", defaults.saturdayCloseText) ?: defaults.saturdayCloseText,
            sundayEnabled = prefs.getBoolean("sundayEnabled", defaults.sundayEnabled),
            sundayOpenText = prefs.getString("sundayOpenText", defaults.sundayOpenText) ?: defaults.sundayOpenText,
            sundayCloseText = prefs.getString("sundayCloseText", defaults.sundayCloseText) ?: defaults.sundayCloseText,
            autoDetectOffHours = prefs.getBoolean("autoDetectOffHours", defaults.autoDetectOffHours),
            offHoursSurchargeType = runCatching { SurchargeType.valueOf(offType!!) }.getOrDefault(defaults.offHoursSurchargeType),
            offHoursSurchargeValue = prefs.getString("offHoursSurchargeValue", defaults.offHoursSurchargeValue.toString())?.toDoubleOrNull() ?: defaults.offHoursSurchargeValue,
            holidaySurchargeType = runCatching { SurchargeType.valueOf(holType!!) }.getOrDefault(defaults.holidaySurchargeType),
            holidaySurchargeValue = prefs.getString("holidaySurchargeValue", defaults.holidaySurchargeValue.toString())?.toDoubleOrNull() ?: defaults.holidaySurchargeValue,
            rainOrHighDemandSurchargeType = runCatching { SurchargeType.valueOf(rainType!!) }.getOrDefault(defaults.rainOrHighDemandSurchargeType),
            rainOrHighDemandSurchargeValue = prefs.getString("rainOrHighDemandSurchargeValue", defaults.rainOrHighDemandSurchargeValue.toString())?.toDoubleOrNull() ?: defaults.rainOrHighDemandSurchargeValue,
            roundingMode = runCatching { RoundingMode.valueOf(roundingName!!) }.getOrDefault(defaults.roundingMode),
            defaultShareFormat = runCatching { ShareOutputFormat.valueOf(shareFmtName!!) }.getOrDefault(defaults.defaultShareFormat),
            preferentialThreshold = prefs.getString("preferentialThreshold", defaults.preferentialThreshold.toString())?.toDoubleOrNull() ?: defaults.preferentialThreshold,
            preferentialDiscountPercent = prefs.getString("preferentialDiscountPercent", defaults.preferentialDiscountPercent.toString())?.toDoubleOrNull() ?: defaults.preferentialDiscountPercent,
            preferentialAutoPrompt = prefs.getBoolean("preferentialAutoPrompt", defaults.preferentialAutoPrompt),
            customerMessageTemplate = prefs.getString("customerMessageTemplate", defaults.customerMessageTemplate) ?: defaults.customerMessageTemplate,
            driverDispatchTemplate = prefs.getString("driverDispatchTemplate", defaults.driverDispatchTemplate) ?: defaults.driverDispatchTemplate
        )
    }

    fun saveConfig(config: StoreAndPricingConfig) {
        prefs.edit().apply {
            putString("storeName", config.storeName)
            putString("storePlusCode", config.storePlusCode)
            putString("storeMapsUrl", config.storeMapsUrl)
            putString("storeLat", config.storeLat.toString())
            putString("storeLng", config.storeLng.toString())
            putString("currencySymbol", config.currencySymbol)
            putString("usdExchangeRate", config.usdExchangeRate.toString())
            putString("minimumFare", config.minimumFare.toString())
            putString("includedKmInMinimum", config.includedKmInMinimum.toString())
            putString("costPerExtraKm", config.costPerExtraKm.toString())
            putString("defaultCalculationMode", config.defaultCalculationMode.name)
            putString("straightLineFactor", config.straightLineFactor.toString())
            putInt("businessStartHour", config.businessStartHour)
            putInt("businessEndHour", config.businessEndHour)
            putString("weekdayOpenText", config.weekdayOpenText)
            putString("weekdayCloseText", config.weekdayCloseText)
            putBoolean("saturdayEnabled", config.saturdayEnabled)
            putString("saturdayOpenText", config.saturdayOpenText)
            putString("saturdayCloseText", config.saturdayCloseText)
            putBoolean("sundayEnabled", config.sundayEnabled)
            putString("sundayOpenText", config.sundayOpenText)
            putString("sundayCloseText", config.sundayCloseText)
            putBoolean("autoDetectOffHours", config.autoDetectOffHours)
            putString("offHoursSurchargeType", config.offHoursSurchargeType.name)
            putString("offHoursSurchargeValue", config.offHoursSurchargeValue.toString())
            putString("holidaySurchargeType", config.holidaySurchargeType.name)
            putString("holidaySurchargeValue", config.holidaySurchargeValue.toString())
            putString("rainOrHighDemandSurchargeType", config.rainOrHighDemandSurchargeType.name)
            putString("rainOrHighDemandSurchargeValue", config.rainOrHighDemandSurchargeValue.toString())
            putString("roundingMode", config.roundingMode.name)
            putString("defaultShareFormat", config.defaultShareFormat.name)
            putString("preferentialThreshold", config.preferentialThreshold.toString())
            putString("preferentialDiscountPercent", config.preferentialDiscountPercent.toString())
            putBoolean("preferentialAutoPrompt", config.preferentialAutoPrompt)
            putString("customerMessageTemplate", config.customerMessageTemplate)
            putString("driverDispatchTemplate", config.driverDispatchTemplate)
            apply()
        }
    }

    fun loadCouriers(): List<CourierDriver> {
        val raw = prefs.getString("couriers_json", null) ?: return defaultCouriers()
        return try {
            val arr = JSONArray(raw)
            val list = ArrayList<CourierDriver>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                list.add(
                    CourierDriver(
                        id = obj.optString("id"),
                        name = obj.optString("name"),
                        initials = obj.optString("initials", "RP"),
                        badgeTag = obj.optString("badgeTag", "Tienda"),
                        vehicleType = obj.optString("vehicleType", "Motocicleta"),
                        vehicleModel = obj.optString("vehicleModel", "Moto 125cc"),
                        plate = obj.optString("plate"),
                        phone = obj.optString("phone"),
                        documentId = obj.optString("documentId", ""),
                        shift = obj.optString("shift", "Mañana (8a-4p)"),
                        rating = obj.optDouble("rating", 4.9),
                        status = runCatching { CourierStatus.valueOf(obj.optString("status")) }.getOrDefault(CourierStatus.AVAILABLE),
                        statusDetail = obj.optString("statusDetail", "Disponible en tienda matriz"),
                        includeNameInCustomerMessage = obj.optBoolean("includeNameInCustomerMessage", true),
                        includePhoneInCustomerMessage = obj.optBoolean("includePhoneInCustomerMessage", true),
                        accessToken = obj.optString("accessToken", "").ifBlank {
                            if (obj.optString("id") == "c_walter") "5328" else (1000..9999).random().toString()
                        },
                        tokenActive = obj.optBoolean("tokenActive", true)
                    )
                )
            }
            // Eliminar repartidores de prueba antiguos y dejar únicamente repartidores reales o Walter por defecto
            val cleaned = list.filterNot { c ->
                c.name.equals("Marcos Morales", ignoreCase = true) ||
                c.name.equals("Carlos Mendoza", ignoreCase = true) ||
                c.name.equals("Javier Peña", ignoreCase = true)
            }
            if (cleaned.isEmpty()) defaultCouriers() else cleaned
        } catch (_: Exception) {
            defaultCouriers()
        }
    }

    fun saveCouriers(couriers: List<CourierDriver>) {
        val arr = JSONArray()
        couriers.forEach { c ->
            arr.put(
                JSONObject().apply {
                    put("id", c.id)
                    put("name", c.name)
                    put("initials", c.initials)
                    put("badgeTag", c.badgeTag)
                    put("vehicleType", c.vehicleType)
                    put("vehicleModel", c.vehicleModel)
                    put("plate", c.plate)
                    put("phone", c.phone)
                    put("documentId", c.documentId)
                    put("shift", c.shift)
                    put("rating", c.rating)
                    put("status", c.status.name)
                    put("statusDetail", c.statusDetail)
                    put("includeNameInCustomerMessage", c.includeNameInCustomerMessage)
                    put("includePhoneInCustomerMessage", c.includePhoneInCustomerMessage)
                    put("accessToken", c.accessToken)
                    put("tokenActive", c.tokenActive)
                }
            )
        }
        prefs.edit().putString("couriers_json", arr.toString()).apply()
    }

    fun loadZones(): List<SpecialZoneRule> {
        val raw = prefs.getString("zones_json", null)
        if (raw == null) {
            val defaults = defaultZones()
            saveZones(defaults)
            return defaults
        }
        return try {
            val arr = JSONArray(raw)
            val list = ArrayList<SpecialZoneRule>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val name = obj.optString("name")
                val fallback = defaultCoordinateAndRadiusForName(name)
                list.add(
                    SpecialZoneRule(
                        id = obj.optString("id"),
                        name = name,
                        iconEmoji = obj.optString("iconEmoji", "📍"),
                        basePrice = obj.optDouble("basePrice", 100.0),
                        centerLat = obj.optDouble("centerLat", fallback.first),
                        centerLng = obj.optDouble("centerLng", fallback.second),
                        radiusKm = obj.optDouble("radiusKm", fallback.third),
                        appliesExtraKm = obj.optBoolean("appliesExtraKm", true),
                        extraKmPrice = obj.optDouble("extraKmPrice", 10.0)
                    )
                )
            }
            list
        } catch (_: Exception) {
            defaultZones()
        }
    }

    fun saveZones(zones: List<SpecialZoneRule>) {
        val arr = JSONArray()
        zones.forEach { z ->
            arr.put(
                JSONObject().apply {
                    put("id", z.id)
                    put("name", z.name)
                    put("iconEmoji", z.iconEmoji)
                    put("basePrice", z.basePrice)
                    put("centerLat", z.centerLat)
                    put("centerLng", z.centerLng)
                    put("radiusKm", z.radiusKm)
                    put("appliesExtraKm", z.appliesExtraKm)
                    put("extraKmPrice", z.extraKmPrice)
                }
            )
        }
        prefs.edit().putString("zones_json", arr.toString()).apply()
    }

    fun loadCatalogProducts(): List<CatalogProductPreset> {
        val raw = prefs.getString("catalog_products_json", null) ?: return defaultCatalogProducts()
        return try {
            val arr = JSONArray(raw)
            val list = ArrayList<CatalogProductPreset>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val name = obj.optString("name").trim()
                val price = obj.optDouble("price", 0.0)
                if (name.isNotBlank() && price > 0.0) {
                    list.add(
                        CatalogProductPreset(
                            id = obj.optString("id").ifBlank { "prod_$i" },
                            name = name,
                            price = price
                        )
                    )
                }
            }
            if (list.isEmpty()) defaultCatalogProducts() else list
        } catch (_: Exception) {
            defaultCatalogProducts()
        }
    }

    fun saveCatalogProducts(products: List<CatalogProductPreset>) {
        val arr = JSONArray()
        products.forEach { p ->
            arr.put(
                JSONObject().apply {
                    put("id", p.id)
                    put("name", p.name)
                    put("price", p.price)
                }
            )
        }
        prefs.edit().putString("catalog_products_json", arr.toString()).apply()
    }

    fun loadHistory(): List<SavedQuoteRecord> {
        val raw = prefs.getString("quote_history_json", null) ?: return emptyList()
        val todayIso = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
        return try {
            val arr = JSONArray(raw)
            val list = ArrayList<SavedQuoteRecord>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                list.add(
                    SavedQuoteRecord(
                        id = obj.optString("id"),
                        dateIso = obj.optString("dateIso", todayIso).ifBlank { todayIso },
                        timestamp = obj.optString("timestamp"),
                        customerNote = obj.optString("customerNote"),
                        customerPhone = obj.optString("customerPhone", ""),
                        orderComments = obj.optString("orderComments", ""),
                        approximateDeliveryTime = obj.optString("approximateDeliveryTime", ""),
                        receiptPhotoUri = obj.optString("receiptPhotoUri", ""),
                        courierName = obj.optString("courierName", "Walter"),
                        courierInitials = obj.optString("courierInitials", "W"),
                        courierPhone = obj.optString("courierPhone", ""),
                        paymentMethod = runCatching { PaymentMethodType.valueOf(obj.optString("paymentMethod")) }.getOrDefault(PaymentMethodType.CASH),
                        transferBank = obj.optString("transferBank", "BAC"),
                        paymentDetail = obj.optString("paymentDetail", "Pago contra entrega"),
                        receiptId = obj.optString("receiptId", "#CS-88421"),
                        destinationLat = obj.optDouble("destinationLat"),
                        destinationLng = obj.optDouble("destinationLng"),
                        destinationLabel = obj.optString("destinationLabel"),
                        capturedAtTime = obj.optString("capturedAtTime", ""),
                        distanceKm = obj.optDouble("distanceKm"),
                        durationMinutes = obj.optInt("durationMinutes", 14),
                        modeLabel = obj.optString("modeLabel"),
                        surchargesSummary = obj.optString("surchargesSummary"),
                        productAmount = obj.optDouble("productAmount", 0.0),
                        deliveryFee = obj.optDouble("deliveryFee", obj.optDouble("totalAmount", 0.0)),
                        totalAmount = obj.optDouble("totalAmount"),
                        currencySymbol = obj.optString("currencySymbol", "C$"),
                        orderStatus = runCatching { OrderStatus.valueOf(obj.optString("orderStatus")) }.getOrDefault(OrderStatus.EN_RUTA),
                        driverSettlementNote = obj.optString("driverSettlementNote", ""),
                        isDriverPaid = obj.optBoolean("isDriverPaid", runCatching { PaymentMethodType.valueOf(obj.optString("paymentMethod")) }.getOrDefault(PaymentMethodType.CASH) == PaymentMethodType.CASH),
                        driverPaidAt = obj.optString("driverPaidAt", ""),
                        isPaymentPendingOnDelivery = obj.optBoolean("isPaymentPendingOnDelivery", false),
                        partialTransferAmount = obj.optDouble("partialTransferAmount", 0.0),
                        partialCashAmount = obj.optDouble("partialCashAmount", 0.0),
                        cashPaidAmount = obj.optDouble("cashPaidAmount", 0.0),
                        cashPaidCurrency = runCatching { CashPaymentCurrency.valueOf(obj.optString("cashPaidCurrency")) }.getOrDefault(CashPaymentCurrency.NIO),
                        exchangeRateUsed = obj.optDouble("exchangeRateUsed", 36.60).takeIf { it > 0.0 } ?: 36.60,
                        changeProvider = runCatching { ChangeProvider.valueOf(obj.optString("changeProvider")) }.getOrDefault(ChangeProvider.NONE),
                        changeAmount = obj.optDouble("changeAmount", 0.0),
                        storeChangeAdvance = obj.optDouble("storeChangeAdvance", 0.0),
                        cashPaidNioAmount = obj.optDouble("cashPaidNioAmount", 0.0),
                        cashPaidUsdAmount = obj.optDouble("cashPaidUsdAmount", 0.0),
                        courierId = obj.optString("courierId", ""),
                        paymentLines = parsePaymentLines(obj.optJSONArray("paymentLines")),
                        createdByUserId = obj.optString("createdByUserId", ""),
                        createdByName = obj.optString("createdByName", ""),
                        updatedByName = obj.optString("updatedByName", ""),
                        updatedAtMillis = obj.optLong("updatedAtMillis", 0L),
                        deliveredAt = obj.optString("deliveredAt", ""),
                        driverComments = parseOrderComments(obj.optJSONArray("driverComments"))
                    )
                )
            }
            list
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveHistory(records: List<SavedQuoteRecord>) {
        val arr = JSONArray()
        records.take(300).forEach { record ->
            val obj = JSONObject().apply {
                put("id", record.id)
                put("dateIso", record.dateIso)
                put("timestamp", record.timestamp)
                put("customerNote", record.customerNote)
                put("customerPhone", record.customerPhone)
                put("orderComments", record.orderComments)
                put("approximateDeliveryTime", record.approximateDeliveryTime)
                put("receiptPhotoUri", record.receiptPhotoUri)
                put("courierName", record.courierName)
                put("courierInitials", record.courierInitials)
                put("courierPhone", record.courierPhone)
                put("paymentMethod", record.paymentMethod.name)
                put("transferBank", record.transferBank)
                put("paymentDetail", record.paymentDetail)
                put("receiptId", record.receiptId)
                put("destinationLat", record.destinationLat)
                put("destinationLng", record.destinationLng)
                put("destinationLabel", record.destinationLabel)
                put("capturedAtTime", record.capturedAtTime)
                put("distanceKm", record.distanceKm)
                put("durationMinutes", record.durationMinutes)
                put("modeLabel", record.modeLabel)
                put("surchargesSummary", record.surchargesSummary)
                put("productAmount", record.productAmount)
                put("deliveryFee", record.deliveryFee)
                put("totalAmount", record.totalAmount)
                put("currencySymbol", record.currencySymbol)
                put("orderStatus", record.orderStatus.name)
                put("driverSettlementNote", record.driverSettlementNote)
                put("isDriverPaid", record.isDriverPaid)
                put("driverPaidAt", record.driverPaidAt)
                put("isPaymentPendingOnDelivery", record.isPaymentPendingOnDelivery)
                put("partialTransferAmount", record.partialTransferAmount)
                put("partialCashAmount", record.partialCashAmount)
                put("cashPaidAmount", record.cashPaidAmount)
                put("cashPaidCurrency", record.cashPaidCurrency.name)
                put("exchangeRateUsed", record.exchangeRateUsed)
                put("changeProvider", record.changeProvider.name)
                put("changeAmount", record.changeAmount)
                put("storeChangeAdvance", record.storeChangeAdvance)
                put("cashPaidNioAmount", record.cashPaidNioAmount)
                put("cashPaidUsdAmount", record.cashPaidUsdAmount)
                put("courierId", record.courierId)
                put("paymentLines", serializePaymentLines(record.paymentLines))
                put("createdByUserId", record.createdByUserId)
                put("createdByName", record.createdByName)
                put("updatedByName", record.updatedByName)
                put("updatedAtMillis", record.updatedAtMillis)
                put("deliveredAt", record.deliveredAt)
                put("driverComments", serializeOrderComments(record.driverComments))
            }
            arr.put(obj)
        }
        prefs.edit().putString("quote_history_json", arr.toString()).apply()
    }

    fun loadStaffMembers(): List<StaffMember> {
        val raw = prefs.getString("staff_members_json", null) ?: return defaultStaffMembers().also { saveStaffMembers(it) }
        return try {
            val arr = JSONArray(raw)
            val list = ArrayList<StaffMember>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                list.add(
                    StaffMember(
                        id = obj.optString("id"),
                        name = obj.optString("name"),
                        role = runCatching { UserRole.valueOf(obj.optString("role")) }.getOrDefault(UserRole.DISPATCHER),
                        accessToken = obj.optString("accessToken"),
                        active = obj.optBoolean("active", true)
                    )
                )
            }
            if (list.isEmpty()) defaultStaffMembers() else list
        } catch (_: Exception) {
            defaultStaffMembers()
        }
    }

    fun saveStaffMembers(staff: List<StaffMember>) {
        val arr = JSONArray()
        staff.forEach { s ->
            arr.put(
                JSONObject().apply {
                    put("id", s.id)
                    put("name", s.name)
                    put("role", s.role.name)
                    put("accessToken", s.accessToken)
                    put("active", s.active)
                }
            )
        }
        prefs.edit().putString("staff_members_json", arr.toString()).apply()
    }

    fun loadActiveSession(): ActiveSession? {
        val raw = prefs.getString("active_session_json", null) ?: return null
        return try {
            val obj = JSONObject(raw)
            val userId = obj.optString("userId")
            val token = obj.optString("accessToken")
            if (userId.isBlank() || token.isBlank()) return null
            ActiveSession(
                userId = userId,
                displayName = obj.optString("displayName", "Usuario"),
                role = runCatching { UserRole.valueOf(obj.optString("role")) }.getOrDefault(UserRole.DISPATCHER),
                accessToken = token,
                courierId = obj.optString("courierId", ""),
                isCloudLinked = obj.optBoolean("isCloudLinked", false)
            )
        } catch (_: Exception) {
            null
        }
    }

    fun saveActiveSession(session: ActiveSession?) {
        if (session == null) {
            prefs.edit().remove("active_session_json").apply()
            return
        }
        val obj = JSONObject().apply {
            put("userId", session.userId)
            put("displayName", session.displayName)
            put("role", session.role.name)
            put("accessToken", session.accessToken)
            put("courierId", session.courierId)
            put("isCloudLinked", session.isCloudLinked)
        }
        prefs.edit().putString("active_session_json", obj.toString()).apply()
    }

    private fun defaultStaffMembers(): List<StaffMember> = listOf(
        StaffMember(
            id = "staff_admin",
            name = "Admin Principal",
            role = UserRole.ADMIN,
            accessToken = "1001",
            active = true
        ),
        StaffMember(
            id = "staff_caja1",
            name = "Caja 1",
            role = UserRole.DISPATCHER,
            accessToken = "1002",
            active = true
        )
    )

    private fun parsePaymentLines(arr: JSONArray?): List<PaymentLine> {
        if (arr == null || arr.length() == 0) return emptyList()
        val list = ArrayList<PaymentLine>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            list.add(
                PaymentLine(
                    id = obj.optString("id").ifBlank { "pl_$i" },
                    method = runCatching { PaymentLineMethod.valueOf(obj.optString("method")) }.getOrDefault(PaymentLineMethod.CASH),
                    currency = runCatching { LineCurrency.valueOf(obj.optString("currency")) }.getOrDefault(LineCurrency.NIO),
                    amountInLineCurrency = obj.optDouble("amountInLineCurrency", 0.0),
                    bank = runCatching { TransferBankType.valueOf(obj.optString("bank")) }.getOrDefault(TransferBankType.BAC),
                    isPendingOnDelivery = obj.optBoolean("isPendingOnDelivery", false),
                    cashTenderedInLineCurrency = obj.optDouble("cashTenderedInLineCurrency", 0.0),
                    changeProvider = runCatching { ChangeProvider.valueOf(obj.optString("changeProvider")) }.getOrDefault(ChangeProvider.NONE)
                )
            )
        }
        return list
    }

    private fun serializePaymentLines(lines: List<PaymentLine>): JSONArray {
        val arr = JSONArray()
        lines.forEach { line ->
            arr.put(
                JSONObject().apply {
                    put("id", line.id)
                    put("method", line.method.name)
                    put("currency", line.currency.name)
                    put("amountInLineCurrency", line.amountInLineCurrency)
                    put("bank", line.bank.name)
                    put("isPendingOnDelivery", line.isPendingOnDelivery)
                    put("cashTenderedInLineCurrency", line.cashTenderedInLineCurrency)
                    put("changeProvider", line.changeProvider.name)
                }
            )
        }
        return arr
    }

    private fun parseOrderComments(arr: JSONArray?): List<OrderComment> {
        if (arr == null || arr.length() == 0) return emptyList()
        val list = ArrayList<OrderComment>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            list.add(
                OrderComment(
                    id = obj.optString("id").ifBlank { "cmt_$i" },
                    authorName = obj.optString("authorName", ""),
                    authorRole = obj.optString("authorRole", ""),
                    message = obj.optString("message", ""),
                    timestamp = obj.optString("timestamp", ""),
                    createdAtMillis = obj.optLong("createdAtMillis", 0L)
                )
            )
        }
        return list
    }

    private fun serializeOrderComments(comments: List<OrderComment>): JSONArray {
        val arr = JSONArray()
        comments.forEach { c ->
            arr.put(
                JSONObject().apply {
                    put("id", c.id)
                    put("authorName", c.authorName)
                    put("authorRole", c.authorRole)
                    put("message", c.message)
                    put("timestamp", c.timestamp)
                    put("createdAtMillis", c.createdAtMillis)
                }
            )
        }
        return arr
    }

    private fun defaultCouriers(): List<CourierDriver> = listOf(
        CourierDriver(
            id = "c_walter",
            name = "Walter",
            initials = "W",
            badgeTag = "Motorizado",
            vehicleType = "Motocicleta",
            vehicleModel = "Moto 125cc",
            plate = "M-10294",
            phone = "8888-8888",
            documentId = "",
            shift = "Completo",
            rating = 5.0,
            status = CourierStatus.AVAILABLE,
            statusDetail = "Disponible para entregas",
            accessToken = "5328",
            tokenActive = true
        )
    )

    private fun defaultCoordinateAndRadiusForName(name: String): Triple<Double, Double, Double> {
        val lower = name.lowercase(Locale.ROOT)
        return when {
            lower.contains("sandino") -> Triple(12.1564, -86.3489, 2.5)
            lower.contains("ticuantepe") -> Triple(12.0228, -86.2044, 2.5)
            lower.contains("tipitapa") -> Triple(12.1972, -86.0969, 3.0)
            lower.contains("mateare") -> Triple(12.2356, -86.4283, 2.5)
            lower.contains("crucero") -> Triple(11.9906, -86.3094, 2.5)
            else -> Triple(12.1364, -86.2513, 2.5)
        }
    }

    private fun defaultZones(): List<SpecialZoneRule> = listOf(
        SpecialZoneRule(
            id = "z1",
            name = "Ciudad Sandino",
            iconEmoji = "🏙️",
            basePrice = 100.0,
            centerLat = 12.1564,
            centerLng = -86.3489,
            radiusKm = 2.5,
            appliesExtraKm = true,
            extraKmPrice = 10.0
        ),
        SpecialZoneRule(
            id = "z2",
            name = "Ticuantepe",
            iconEmoji = "🌲",
            basePrice = 120.0,
            centerLat = 12.0228,
            centerLng = -86.2044,
            radiusKm = 2.5,
            appliesExtraKm = true,
            extraKmPrice = 10.0
        ),
        SpecialZoneRule(
            id = "z3",
            name = "Tipitapa",
            iconEmoji = "🏭",
            basePrice = 120.0,
            centerLat = 12.1972,
            centerLng = -86.0969,
            radiusKm = 3.0,
            appliesExtraKm = true,
            extraKmPrice = 10.0
        )
    )

    private fun defaultSampleHistory(): List<SavedQuoteRecord> = listOf(
        SavedQuoteRecord(
            id = "h1",
            timestamp = "12:20 PM",
            customerNote = "María Fernanda Pérez",
            customerPhone = "+505 8899-1122",
            courierName = "Marcos Morales",
            courierInitials = "MM",
            paymentMethod = PaymentMethodType.CASH,
            paymentDetail = "Vuelto: C$ 38.00 (Billete C$ 100)",
            receiptId = "#CP-88421",
            destinationLat = 12.132800,
            destinationLng = -86.269400,
            destinationLabel = "Rotonda Cristo Rey 2c al sur, Casa #14",
            capturedAtTime = "12:18 PM",
            distanceKm = 4.2,
            durationMinutes = 14,
            modeLabel = "Ruta Calles",
            surchargesSummary = "Entregar en portón negro, llamar antes de llegar.",
            totalAmount = 62.0,
            currencySymbol = "C$"
        ),
        SavedQuoteRecord(
            id = "h2",
            timestamp = "11:05 AM",
            customerNote = "Andrea Morales",
            customerPhone = "+505 7744-8833",
            courierName = "Javier Peña",
            courierInitials = "JP",
            paymentMethod = PaymentMethodType.TRANSFER,
            paymentDetail = "Ref: #TR-9942",
            receiptId = "#TR-9942",
            destinationLat = 12.144500,
            destinationLng = -86.273100,
            destinationLabel = "Plaza Inter 1c al lago, Módulo B-4",
            capturedAtTime = "11:00 AM",
            distanceKm = 6.8,
            durationMinutes = 22,
            modeLabel = "Ruta Calles",
            surchargesSummary = "Dejar con recepción de oficinas. Cliente pagó anticipado con BAC Móvil.",
            totalAmount = 85.0,
            currencySymbol = "C$"
        ),
        SavedQuoteRecord(
            id = "h3",
            timestamp = "09:40 AM",
            customerNote = "Dr. Javier Ruiz",
            customerPhone = "+505 8433-2211",
            courierName = "Carlos Mendoza",
            courierInitials = "CM",
            paymentMethod = PaymentMethodType.POS,
            paymentDetail = "Llevar POS (Tarjeta)",
            receiptId = "#POS-3019",
            destinationLat = 12.138900,
            destinationLng = -86.286200,
            destinationLabel = "Hospital Militar 3c abajo",
            capturedAtTime = "09:35 AM",
            distanceKm = 2.1,
            durationMinutes = 8,
            modeLabel = "Ruta Calles",
            surchargesSummary = "Entrega de documentos urgentes, firma recibida en recepción.",
            totalAmount = 45.0,
            currencySymbol = "C$"
        )
    )
}
