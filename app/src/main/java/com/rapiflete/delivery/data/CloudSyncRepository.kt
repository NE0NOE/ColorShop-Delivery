package com.rapiflete.delivery.data

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.PersistentCacheSettings
import com.google.firebase.firestore.SetOptions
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
import kotlinx.coroutines.tasks.await

class CloudSyncRepository(
    context: Context,
    private val localRepo: PreferencesRepository
) {
    private val appContext = context.applicationContext

    val isCloudAvailable: Boolean by lazy {
        runCatching {
            val apps = FirebaseApp.getApps(appContext)
            if (apps.isNotEmpty()) {
                true
            } else {
                FirebaseApp.initializeApp(appContext) != null
            }
        }.getOrDefault(false)
    }

    private val firestore: FirebaseFirestore? by lazy {
        if (!isCloudAvailable) null
        else runCatching {
            val instance = FirebaseFirestore.getInstance()
            val settings = FirebaseFirestoreSettings.Builder()
                .setLocalCacheSettings(PersistentCacheSettings.newBuilder().build())
                .build()
            instance.firestoreSettings = settings
            instance
        }.getOrNull()
    }

    private val auth: FirebaseAuth? by lazy {
        if (!isCloudAvailable) null else runCatching { FirebaseAuth.getInstance() }.getOrNull()
    }

    private fun storeDoc() = firestore?.collection("stores")?.document("colorshop")

    suspend fun ensureAnonymousAuth(): String? {
        val firebaseAuth = auth ?: return null
        firebaseAuth.currentUser?.uid?.let { return it }
        return runCatching {
            firebaseAuth.signInAnonymously().await().user?.uid
        }.getOrNull()
    }

    suspend fun loginWithToken(rawCode: String, isDriverApp: Boolean): Result<ActiveSession> {
        val code = rawCode.trim()
        if (code.length < 4) {
            return Result.failure(IllegalArgumentException("Ingresa un código de acceso válido (mínimo 4 dígitos)."))
        }

        if (!isCloudAvailable || firestore == null) {
            return loginLocally(code, isDriverApp)
        }

        return try {
            val uid = ensureAnonymousAuth()
                ?: return Result.failure(IllegalStateException("No se pudo iniciar la sesión segura en Firebase."))
            val store = storeDoc()
                ?: return Result.failure(IllegalStateException("Firestore no disponible."))

            val tokenRef = store.collection("access_tokens").document(code)
            var snap = tokenRef.get().await()

            if (!snap.exists() && code == "1001" && !isDriverApp) {
                bootstrapInitialStore(uid)
                snap = tokenRef.get().await()
            }

            if (!snap.exists()) {
                return Result.failure(IllegalArgumentException("Código inválido. Verifica el token asignado por ColorShop."))
            }

            val active = snap.getBoolean("active") ?: false
            if (!active) {
                return Result.failure(IllegalStateException("Este código fue desactivado o revocado por la tienda."))
            }

            val roleStr = snap.getString("role") ?: UserRole.DISPATCHER.name
            val role = runCatching { UserRole.valueOf(roleStr) }.getOrDefault(UserRole.DISPATCHER)
            val userId = snap.getString("userId") ?: ""
            val displayName = snap.getString("displayName") ?: "Usuario"
            val courierId = snap.getString("courierId") ?: ""

            if (isDriverApp && role != UserRole.COURIER) {
                return Result.failure(IllegalArgumentException("Este código pertenece a Tienda. Usa la app ColorShop Delivery o solicita un código de motorizado."))
            }
            if (!isDriverApp && role == UserRole.COURIER) {
                return Result.failure(IllegalArgumentException("Este código es de Motorizado. Úsalo en la app ColorShop Motorizado."))
            }

            val sessionPayload = mapOf(
                "userId" to userId,
                "displayName" to displayName,
                "role" to role.name,
                "courierId" to courierId,
                "tokenCode" to code,
                "active" to true,
                "linkedAtMillis" to System.currentTimeMillis()
            )
            store.collection("sessions").document(uid).set(sessionPayload).await()

            val session = ActiveSession(
                userId = userId,
                displayName = displayName,
                role = role,
                accessToken = code,
                courierId = courierId,
                isCloudLinked = true
            )
            localRepo.saveActiveSession(session)
            Result.success(session)
        } catch (e: Exception) {
            Result.failure(Exception("Error al validar código en Firebase: ${e.localizedMessage ?: "sin conexión"}"))
        }
    }

    suspend fun refreshSessionIfCloud(session: ActiveSession): Boolean {
        if (!isCloudAvailable || firestore == null) return false
        val uid = ensureAnonymousAuth() ?: return false
        val store = storeDoc() ?: return false
        return runCatching {
            val tokenSnap = store.collection("access_tokens").document(session.accessToken).get().await()
            if (!tokenSnap.exists() || tokenSnap.getBoolean("active") != true) {
                return false
            }
            val sessionPayload = mapOf(
                "userId" to (tokenSnap.getString("userId") ?: session.userId),
                "displayName" to (tokenSnap.getString("displayName") ?: session.displayName),
                "role" to (tokenSnap.getString("role") ?: session.role.name),
                "courierId" to (tokenSnap.getString("courierId") ?: session.courierId),
                "tokenCode" to session.accessToken,
                "active" to true,
                "linkedAtMillis" to System.currentTimeMillis()
            )
            store.collection("sessions").document(uid).set(sessionPayload).await()
            true
        }.getOrDefault(false)
    }

    private fun loginLocally(code: String, isDriverApp: Boolean): Result<ActiveSession> {
        if (isDriverApp) {
            val courier = localRepo.loadCouriers().firstOrNull { it.accessToken == code }
                ?: return Result.failure(IllegalArgumentException("Código de motorizado no encontrado en modo local (prueba 5328 para Walter)."))
            if (!courier.tokenActive) {
                return Result.failure(IllegalStateException("El acceso de ${courier.name} está desactivado."))
            }
            val session = ActiveSession(
                userId = courier.id,
                displayName = courier.name,
                role = UserRole.COURIER,
                accessToken = code,
                courierId = courier.id,
                isCloudLinked = false
            )
            localRepo.saveActiveSession(session)
            return Result.success(session)
        } else {
            val staff = localRepo.loadStaffMembers().firstOrNull { it.accessToken == code }
                ?: return Result.failure(IllegalArgumentException("Código no encontrado en modo local (Admin: 1001 · Caja 1: 1002)."))
            if (!staff.active) {
                return Result.failure(IllegalStateException("El acceso de ${staff.name} está desactivado."))
            }
            val session = ActiveSession(
                userId = staff.id,
                displayName = staff.name,
                role = staff.role,
                accessToken = code,
                courierId = "",
                isCloudLinked = false
            )
            localRepo.saveActiveSession(session)
            return Result.success(session)
        }
    }

    private suspend fun bootstrapInitialStore(uid: String) {
        val store = storeDoc() ?: return
        val adminTokenMap = mapOf(
            "userId" to "staff_admin",
            "displayName" to "Admin Principal",
            "role" to UserRole.ADMIN.name,
            "courierId" to "",
            "active" to true
        )
        // 1) Crear token raíz 1001 y registrar sesión ADMIN antes de sembrar colecciones protegidas
        store.collection("access_tokens").document("1001").set(adminTokenMap).await()
        store.collection("sessions").document(uid).set(
            adminTokenMap + mapOf(
                "tokenCode" to "1001",
                "linkedAtMillis" to System.currentTimeMillis()
            )
        ).await()

        // 2) Sembrar personal de tienda y motorizados iniciales
        val localStaff = localRepo.loadStaffMembers()
        localStaff.forEach { member ->
            store.collection("staff").document(member.id).set(staffToMap(member)).await()
            store.collection("access_tokens").document(member.accessToken).set(
                mapOf(
                    "userId" to member.id,
                    "displayName" to member.name,
                    "role" to member.role.name,
                    "courierId" to "",
                    "active" to member.active
                )
            ).await()
        }

        val localCouriers = localRepo.loadCouriers()
        localCouriers.forEach { courier ->
            store.collection("couriers").document(courier.id).set(courierToMap(courier)).await()
            if (courier.accessToken.isNotBlank()) {
                store.collection("access_tokens").document(courier.accessToken).set(
                    mapOf(
                        "userId" to courier.id,
                        "displayName" to courier.name,
                        "role" to UserRole.COURIER.name,
                        "courierId" to courier.id,
                        "active" to courier.tokenActive
                    )
                ).await()
            }
        }

        saveStoreConfig(
            config = localRepo.loadConfig(),
            zones = localRepo.loadZones(),
            catalog = localRepo.loadCatalogProducts()
        )

        // Migrar historial local inicial si la tienda ya tenía pedidos en el dispositivo principal
        localRepo.loadHistory().take(50).forEach { record ->
            val fixedRecord = if (record.courierId.isBlank()) {
                val matchedCourier = localCouriers.firstOrNull {
                    it.name.equals(record.courierName, ignoreCase = true)
                }
                record.copy(
                    courierId = matchedCourier?.id ?: "",
                    createdByName = record.createdByName.ifBlank { "Admin Principal" },
                    createdByUserId = record.createdByUserId.ifBlank { "staff_admin" }
                )
            } else record
            store.collection("orders").document(fixedRecord.id).set(orderToMap(fixedRecord)).await()
        }
    }

    fun observeStoreOrders(onUpdate: (List<SavedQuoteRecord>) -> Unit): ListenerRegistration? {
        val store = storeDoc() ?: return null
        return store.collection("orders")
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null) return@addSnapshotListener
                val list = snapshot.documents
                    .mapNotNull { doc -> docToOrder(doc) }
                    .sortedByDescending { if (it.updatedAtMillis > 0L) it.updatedAtMillis else 0L }
                onUpdate(list)
            }
    }

    fun observeCourierOrders(courierId: String, onUpdate: (List<SavedQuoteRecord>) -> Unit): ListenerRegistration? {
        val store = storeDoc() ?: return null
        return store.collection("orders")
            .whereEqualTo("courierId", courierId)
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null) return@addSnapshotListener
                val list = snapshot.documents
                    .mapNotNull { doc -> docToOrder(doc) }
                    .sortedByDescending { if (it.updatedAtMillis > 0L) it.updatedAtMillis else 0L }
                onUpdate(list)
            }
    }

    fun observeCouriers(onUpdate: (List<CourierDriver>) -> Unit): ListenerRegistration? {
        val store = storeDoc() ?: return null
        return store.collection("couriers")
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null) return@addSnapshotListener
                val list = snapshot.documents.mapNotNull { docToCourier(it) }
                if (list.isNotEmpty()) onUpdate(list)
            }
    }

    fun observeStaff(onUpdate: (List<StaffMember>) -> Unit): ListenerRegistration? {
        val store = storeDoc() ?: return null
        return store.collection("staff")
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null) return@addSnapshotListener
                val list = snapshot.documents.mapNotNull { docToStaff(it) }
                if (list.isNotEmpty()) onUpdate(list)
            }
    }

    fun observeStoreConfig(
        onUpdate: (StoreAndPricingConfig, List<SpecialZoneRule>, List<CatalogProductPreset>) -> Unit
    ): ListenerRegistration? {
        val store = storeDoc() ?: return null
        return store.collection("config").document("main")
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null || !snapshot.exists()) return@addSnapshotListener
                val config = docToConfig(snapshot)
                val zones = docToZones(snapshot)
                val catalog = docToCatalog(snapshot)
                onUpdate(config, zones, catalog)
            }
    }

    fun observeTokenValidity(tokenCode: String, onRevoked: () -> Unit): ListenerRegistration? {
        val store = storeDoc() ?: return null
        if (tokenCode.isBlank()) return null
        return store.collection("access_tokens").document(tokenCode)
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null) return@addSnapshotListener
                if (!snapshot.exists() || snapshot.getBoolean("active") != true) {
                    onRevoked()
                }
            }
    }

    suspend fun upsertOrder(record: SavedQuoteRecord) {
        val store = storeDoc() ?: return
        runCatching {
            store.collection("orders").document(record.id).set(orderToMap(record), SetOptions.merge()).await()
        }
    }

    suspend fun updateOrderStatus(
        orderId: String,
        newStatus: OrderStatus,
        updatedByName: String,
        deliveredAt: String
    ) {
        val store = storeDoc() ?: return
        val updates = mutableMapOf<String, Any>(
            "orderStatus" to newStatus.name,
            "updatedByName" to updatedByName,
            "updatedAtMillis" to System.currentTimeMillis()
        )
        if (newStatus == OrderStatus.ENTREGADO && deliveredAt.isNotBlank()) {
            updates["deliveredAt"] = deliveredAt
        } else if (newStatus == OrderStatus.EN_RUTA) {
            updates["deliveredAt"] = ""
        }
        runCatching {
            store.collection("orders").document(orderId).update(updates).await()
        }
    }

    suspend fun toggleDriverPaid(orderId: String, isPaid: Boolean, paidAt: String, updatedByName: String) {
        val store = storeDoc() ?: return
        runCatching {
            store.collection("orders").document(orderId).update(
                mapOf(
                    "isDriverPaid" to isPaid,
                    "driverPaidAt" to paidAt,
                    "updatedByName" to updatedByName,
                    "updatedAtMillis" to System.currentTimeMillis()
                )
            ).await()
        }
    }

    suspend fun addOrderComment(orderId: String, comment: OrderComment, updatedByName: String) {
        val store = storeDoc() ?: return
        runCatching {
            store.collection("orders").document(orderId).update(
                mapOf(
                    "driverComments" to FieldValue.arrayUnion(commentToMap(comment)),
                    "updatedByName" to updatedByName,
                    "updatedAtMillis" to System.currentTimeMillis()
                )
            ).await()
        }
    }

    suspend fun deleteOrder(orderId: String) {
        val store = storeDoc() ?: return
        runCatching {
            store.collection("orders").document(orderId).delete().await()
        }
    }

    suspend fun upsertCourier(courier: CourierDriver, previousToken: String? = null, syncAccessToken: Boolean = true) {
        val store = storeDoc() ?: return
        runCatching {
            store.collection("couriers").document(courier.id).set(courierToMap(courier)).await()
            if (syncAccessToken) {
                if (!previousToken.isNullOrBlank() && previousToken != courier.accessToken) {
                    store.collection("access_tokens").document(previousToken).delete().await()
                }
                if (courier.accessToken.isNotBlank()) {
                    store.collection("access_tokens").document(courier.accessToken).set(
                        mapOf(
                            "userId" to courier.id,
                            "displayName" to courier.name,
                            "role" to UserRole.COURIER.name,
                            "courierId" to courier.id,
                            "active" to courier.tokenActive
                        )
                    ).await()
                }
            }
        }
    }

    suspend fun deleteCourier(courier: CourierDriver) {
        val store = storeDoc() ?: return
        runCatching {
            store.collection("couriers").document(courier.id).delete().await()
            if (courier.accessToken.isNotBlank()) {
                store.collection("access_tokens").document(courier.accessToken).delete().await()
            }
        }
    }

    suspend fun upsertStaff(member: StaffMember, previousToken: String? = null) {
        val store = storeDoc() ?: return
        runCatching {
            store.collection("staff").document(member.id).set(staffToMap(member)).await()
            if (!previousToken.isNullOrBlank() && previousToken != member.accessToken) {
                store.collection("access_tokens").document(previousToken).delete().await()
            }
            if (member.accessToken.isNotBlank()) {
                store.collection("access_tokens").document(member.accessToken).set(
                    mapOf(
                        "userId" to member.id,
                        "displayName" to member.name,
                        "role" to member.role.name,
                        "courierId" to "",
                        "active" to member.active
                    )
                ).await()
            }
        }
    }

    suspend fun deleteStaff(member: StaffMember) {
        val store = storeDoc() ?: return
        runCatching {
            store.collection("staff").document(member.id).delete().await()
            if (member.accessToken.isNotBlank()) {
                store.collection("access_tokens").document(member.accessToken).delete().await()
            }
        }
    }

    suspend fun saveStoreConfig(
        config: StoreAndPricingConfig,
        zones: List<SpecialZoneRule>,
        catalog: List<CatalogProductPreset>
    ) {
        val store = storeDoc() ?: return
        val payload = mapOf(
            "storeName" to config.storeName,
            "storePlusCode" to config.storePlusCode,
            "storeMapsUrl" to config.storeMapsUrl,
            "storeLat" to config.storeLat,
            "storeLng" to config.storeLng,
            "currencySymbol" to config.currencySymbol,
            "usdExchangeRate" to config.usdExchangeRate,
            "minimumFare" to config.minimumFare,
            "includedKmInMinimum" to config.includedKmInMinimum,
            "costPerExtraKm" to config.costPerExtraKm,
            "defaultCalculationMode" to config.defaultCalculationMode.name,
            "straightLineFactor" to config.straightLineFactor,
            "businessStartHour" to config.businessStartHour,
            "businessEndHour" to config.businessEndHour,
            "weekdayOpenText" to config.weekdayOpenText,
            "weekdayCloseText" to config.weekdayCloseText,
            "saturdayEnabled" to config.saturdayEnabled,
            "saturdayOpenText" to config.saturdayOpenText,
            "saturdayCloseText" to config.saturdayCloseText,
            "sundayEnabled" to config.sundayEnabled,
            "sundayOpenText" to config.sundayOpenText,
            "sundayCloseText" to config.sundayCloseText,
            "autoDetectOffHours" to config.autoDetectOffHours,
            "offHoursSurchargeType" to config.offHoursSurchargeType.name,
            "offHoursSurchargeValue" to config.offHoursSurchargeValue,
            "holidaySurchargeType" to config.holidaySurchargeType.name,
            "holidaySurchargeValue" to config.holidaySurchargeValue,
            "rainOrHighDemandSurchargeType" to config.rainOrHighDemandSurchargeType.name,
            "rainOrHighDemandSurchargeValue" to config.rainOrHighDemandSurchargeValue,
            "roundingMode" to config.roundingMode.name,
            "defaultShareFormat" to config.defaultShareFormat.name,
            "preferentialThreshold" to config.preferentialThreshold,
            "preferentialDiscountPercent" to config.preferentialDiscountPercent,
            "preferentialAutoPrompt" to config.preferentialAutoPrompt,
            "customerMessageTemplate" to config.customerMessageTemplate,
            "driverDispatchTemplate" to config.driverDispatchTemplate,
            "zones" to zones.map { z ->
                mapOf(
                    "id" to z.id,
                    "name" to z.name,
                    "iconEmoji" to z.iconEmoji,
                    "basePrice" to z.basePrice,
                    "centerLat" to z.centerLat,
                    "centerLng" to z.centerLng,
                    "radiusKm" to z.radiusKm,
                    "appliesExtraKm" to z.appliesExtraKm,
                    "extraKmPrice" to z.extraKmPrice
                )
            },
            "catalogProducts" to catalog.map { p ->
                mapOf(
                    "id" to p.id,
                    "name" to p.name,
                    "price" to p.price
                )
            }
        )
        runCatching {
            store.collection("config").document("main").set(payload).await()
        }
    }

    private fun staffToMap(s: StaffMember): Map<String, Any> = mapOf(
        "id" to s.id,
        "name" to s.name,
        "role" to s.role.name,
        "accessToken" to s.accessToken,
        "active" to s.active
    )

    private fun docToStaff(doc: DocumentSnapshot): StaffMember? {
        val id = doc.getString("id") ?: doc.id
        val name = doc.getString("name") ?: return null
        return StaffMember(
            id = id,
            name = name,
            role = runCatching { UserRole.valueOf(doc.getString("role") ?: "") }.getOrDefault(UserRole.DISPATCHER),
            accessToken = doc.getString("accessToken") ?: "",
            active = doc.getBoolean("active") ?: true
        )
    }

    private fun courierToMap(c: CourierDriver): Map<String, Any> = mapOf(
        "id" to c.id,
        "name" to c.name,
        "initials" to c.initials,
        "badgeTag" to c.badgeTag,
        "vehicleType" to c.vehicleType,
        "vehicleModel" to c.vehicleModel,
        "plate" to c.plate,
        "phone" to c.phone,
        "documentId" to c.documentId,
        "shift" to c.shift,
        "rating" to c.rating,
        "status" to c.status.name,
        "statusDetail" to c.statusDetail,
        "includeNameInCustomerMessage" to c.includeNameInCustomerMessage,
        "includePhoneInCustomerMessage" to c.includePhoneInCustomerMessage,
        "accessToken" to c.accessToken,
        "tokenActive" to c.tokenActive
    )

    private fun docToCourier(doc: DocumentSnapshot): CourierDriver? {
        val name = doc.getString("name") ?: return null
        return CourierDriver(
            id = doc.getString("id") ?: doc.id,
            name = name,
            initials = doc.getString("initials") ?: "RP",
            badgeTag = doc.getString("badgeTag") ?: "Tienda",
            vehicleType = doc.getString("vehicleType") ?: "Motocicleta",
            vehicleModel = doc.getString("vehicleModel") ?: "Moto 125cc",
            plate = doc.getString("plate") ?: "",
            phone = doc.getString("phone") ?: "",
            documentId = doc.getString("documentId") ?: "",
            shift = doc.getString("shift") ?: "Completo",
            rating = doc.getDouble("rating") ?: 4.9,
            status = runCatching { CourierStatus.valueOf(doc.getString("status") ?: "") }.getOrDefault(CourierStatus.AVAILABLE),
            statusDetail = doc.getString("statusDetail") ?: "Disponible",
            includeNameInCustomerMessage = doc.getBoolean("includeNameInCustomerMessage") ?: true,
            includePhoneInCustomerMessage = doc.getBoolean("includePhoneInCustomerMessage") ?: true,
            accessToken = doc.getString("accessToken") ?: "",
            tokenActive = doc.getBoolean("tokenActive") ?: true
        )
    }

    private fun paymentLineToMap(line: PaymentLine): Map<String, Any> = mapOf(
        "id" to line.id,
        "method" to line.method.name,
        "currency" to line.currency.name,
        "amountInLineCurrency" to line.amountInLineCurrency,
        "bank" to line.bank.name,
        "isPendingOnDelivery" to line.isPendingOnDelivery,
        "cashTenderedInLineCurrency" to line.cashTenderedInLineCurrency,
        "changeProvider" to line.changeProvider.name
    )

    private fun commentToMap(c: OrderComment): Map<String, Any> = mapOf(
        "id" to c.id,
        "authorName" to c.authorName,
        "authorRole" to c.authorRole,
        "message" to c.message,
        "timestamp" to c.timestamp,
        "createdAtMillis" to c.createdAtMillis
    )

    private fun orderToMap(r: SavedQuoteRecord): Map<String, Any> = mapOf(
        "id" to r.id,
        "dateIso" to r.dateIso,
        "timestamp" to r.timestamp,
        "customerNote" to r.customerNote,
        "customerPhone" to r.customerPhone,
        "orderComments" to r.orderComments,
        "approximateDeliveryTime" to r.approximateDeliveryTime,
        "receiptPhotoUri" to r.receiptPhotoUri,
        "courierId" to r.courierId,
        "courierName" to r.courierName,
        "courierInitials" to r.courierInitials,
        "courierPhone" to r.courierPhone,
        "paymentMethod" to r.paymentMethod.name,
        "transferBank" to r.transferBank.take(50),
        "paymentDetail" to r.paymentDetail.take(500),
        "receiptId" to r.receiptId.take(50),
        "destinationLat" to r.destinationLat,
        "destinationLng" to r.destinationLng,
        "destinationLabel" to r.destinationLabel.take(500),
        "capturedAtTime" to r.capturedAtTime.take(50),
        "distanceKm" to r.distanceKm,
        "durationMinutes" to r.durationMinutes,
        "modeLabel" to r.modeLabel.take(100),
        "surchargesSummary" to r.surchargesSummary.take(500),
        "productAmount" to r.productAmount,
        "deliveryFee" to r.deliveryFee,
        "totalAmount" to r.totalAmount,
        "currencySymbol" to r.currencySymbol.take(10),
        "orderStatus" to r.orderStatus.name,
        "driverSettlementNote" to r.driverSettlementNote.take(500),
        "isDriverPaid" to r.isDriverPaid,
        "driverPaidAt" to r.driverPaidAt,
        "isPaymentPendingOnDelivery" to r.isPaymentPendingOnDelivery,
        "partialTransferAmount" to r.partialTransferAmount,
        "partialCashAmount" to r.partialCashAmount,
        "cashPaidAmount" to r.cashPaidAmount,
        "cashPaidCurrency" to r.cashPaidCurrency.name,
        "exchangeRateUsed" to r.exchangeRateUsed,
        "changeProvider" to r.changeProvider.name,
        "changeAmount" to r.changeAmount,
        "storeChangeAdvance" to r.storeChangeAdvance,
        "cashPaidNioAmount" to r.cashPaidNioAmount,
        "cashPaidUsdAmount" to r.cashPaidUsdAmount,
        "paymentLines" to r.paymentLines.map(::paymentLineToMap),
        "createdByUserId" to r.createdByUserId,
        "createdByName" to r.createdByName,
        "updatedByName" to r.updatedByName,
        "updatedAtMillis" to r.updatedAtMillis,
        "deliveredAt" to r.deliveredAt,
        "driverComments" to r.driverComments.map(::commentToMap)
    )

    @Suppress("UNCHECKED_CAST")
    private fun docToOrder(doc: DocumentSnapshot): SavedQuoteRecord? {
        val id = doc.getString("id") ?: doc.id
        val customerNote = doc.getString("customerNote") ?: return null
        val rawLines = doc.get("paymentLines") as? List<Map<String, Any?>> ?: emptyList()
        val parsedLines = rawLines.mapIndexed { idx, m ->
            PaymentLine(
                id = (m["id"] as? String)?.ifBlank { "pl_$idx" } ?: "pl_$idx",
                method = runCatching { PaymentLineMethod.valueOf(m["method"] as? String ?: "") }.getOrDefault(PaymentLineMethod.CASH),
                currency = runCatching { LineCurrency.valueOf(m["currency"] as? String ?: "") }.getOrDefault(LineCurrency.NIO),
                amountInLineCurrency = (m["amountInLineCurrency"] as? Number)?.toDouble() ?: 0.0,
                bank = runCatching { TransferBankType.valueOf(m["bank"] as? String ?: "") }.getOrDefault(TransferBankType.BAC),
                isPendingOnDelivery = (m["isPendingOnDelivery"] as? Boolean) ?: false,
                cashTenderedInLineCurrency = (m["cashTenderedInLineCurrency"] as? Number)?.toDouble() ?: 0.0,
                changeProvider = runCatching { ChangeProvider.valueOf(m["changeProvider"] as? String ?: "") }.getOrDefault(ChangeProvider.NONE)
            )
        }
        val rawComments = doc.get("driverComments") as? List<Map<String, Any?>> ?: emptyList()
        val parsedComments = rawComments.mapIndexed { idx, m ->
            OrderComment(
                id = (m["id"] as? String)?.ifBlank { "cmt_$idx" } ?: "cmt_$idx",
                authorName = m["authorName"] as? String ?: "",
                authorRole = m["authorRole"] as? String ?: "",
                message = m["message"] as? String ?: "",
                timestamp = m["timestamp"] as? String ?: "",
                createdAtMillis = (m["createdAtMillis"] as? Number)?.toLong() ?: 0L
            )
        }
        return SavedQuoteRecord(
            id = id,
            dateIso = doc.getString("dateIso") ?: "",
            timestamp = doc.getString("timestamp") ?: "",
            customerNote = customerNote,
            customerPhone = doc.getString("customerPhone") ?: "",
            orderComments = doc.getString("orderComments") ?: "",
            approximateDeliveryTime = doc.getString("approximateDeliveryTime") ?: "",
            receiptPhotoUri = doc.getString("receiptPhotoUri") ?: "",
            courierId = doc.getString("courierId") ?: "",
            courierName = doc.getString("courierName") ?: "Walter",
            courierInitials = doc.getString("courierInitials") ?: "W",
            courierPhone = doc.getString("courierPhone") ?: "",
            paymentMethod = runCatching { PaymentMethodType.valueOf(doc.getString("paymentMethod") ?: "") }.getOrDefault(PaymentMethodType.CASH),
            transferBank = doc.getString("transferBank") ?: "BAC",
            paymentDetail = doc.getString("paymentDetail") ?: "Pago contra entrega",
            receiptId = doc.getString("receiptId") ?: "#CS-88421",
            destinationLat = doc.getDouble("destinationLat") ?: 0.0,
            destinationLng = doc.getDouble("destinationLng") ?: 0.0,
            destinationLabel = doc.getString("destinationLabel") ?: "",
            capturedAtTime = doc.getString("capturedAtTime") ?: "",
            distanceKm = doc.getDouble("distanceKm") ?: 0.0,
            durationMinutes = (doc.getLong("durationMinutes") ?: 14L).toInt(),
            modeLabel = doc.getString("modeLabel") ?: "",
            surchargesSummary = doc.getString("surchargesSummary") ?: "",
            productAmount = doc.getDouble("productAmount") ?: 0.0,
            deliveryFee = doc.getDouble("deliveryFee") ?: 0.0,
            totalAmount = doc.getDouble("totalAmount") ?: 0.0,
            currencySymbol = doc.getString("currencySymbol") ?: "C$",
            orderStatus = runCatching { OrderStatus.valueOf(doc.getString("orderStatus") ?: "") }.getOrDefault(OrderStatus.EN_RUTA),
            driverSettlementNote = doc.getString("driverSettlementNote") ?: "",
            isDriverPaid = doc.getBoolean("isDriverPaid") ?: false,
            driverPaidAt = doc.getString("driverPaidAt") ?: "",
            isPaymentPendingOnDelivery = doc.getBoolean("isPaymentPendingOnDelivery") ?: false,
            partialTransferAmount = doc.getDouble("partialTransferAmount") ?: 0.0,
            partialCashAmount = doc.getDouble("partialCashAmount") ?: 0.0,
            cashPaidAmount = doc.getDouble("cashPaidAmount") ?: 0.0,
            cashPaidCurrency = runCatching { CashPaymentCurrency.valueOf(doc.getString("cashPaidCurrency") ?: "") }.getOrDefault(CashPaymentCurrency.NIO),
            exchangeRateUsed = (doc.getDouble("exchangeRateUsed") ?: 36.60).takeIf { it > 0.0 } ?: 36.60,
            changeProvider = runCatching { ChangeProvider.valueOf(doc.getString("changeProvider") ?: "") }.getOrDefault(ChangeProvider.NONE),
            changeAmount = doc.getDouble("changeAmount") ?: 0.0,
            storeChangeAdvance = doc.getDouble("storeChangeAdvance") ?: 0.0,
            cashPaidNioAmount = doc.getDouble("cashPaidNioAmount") ?: 0.0,
            cashPaidUsdAmount = doc.getDouble("cashPaidUsdAmount") ?: 0.0,
            paymentLines = parsedLines,
            createdByUserId = doc.getString("createdByUserId") ?: "",
            createdByName = doc.getString("createdByName") ?: "",
            updatedByName = doc.getString("updatedByName") ?: "",
            updatedAtMillis = doc.getLong("updatedAtMillis") ?: 0L,
            deliveredAt = doc.getString("deliveredAt") ?: "",
            driverComments = parsedComments
        )
    }

    private fun docToConfig(doc: DocumentSnapshot): StoreAndPricingConfig {
        val d = StoreAndPricingConfig()
        return StoreAndPricingConfig(
            storeName = doc.getString("storeName") ?: d.storeName,
            storePlusCode = doc.getString("storePlusCode") ?: d.storePlusCode,
            storeMapsUrl = doc.getString("storeMapsUrl") ?: d.storeMapsUrl,
            storeLat = doc.getDouble("storeLat") ?: d.storeLat,
            storeLng = doc.getDouble("storeLng") ?: d.storeLng,
            currencySymbol = doc.getString("currencySymbol") ?: d.currencySymbol,
            usdExchangeRate = (doc.getDouble("usdExchangeRate") ?: d.usdExchangeRate).takeIf { it > 0.0 } ?: d.usdExchangeRate,
            minimumFare = doc.getDouble("minimumFare") ?: d.minimumFare,
            includedKmInMinimum = doc.getDouble("includedKmInMinimum") ?: d.includedKmInMinimum,
            costPerExtraKm = doc.getDouble("costPerExtraKm") ?: d.costPerExtraKm,
            defaultCalculationMode = runCatching { DistanceCalculationMode.valueOf(doc.getString("defaultCalculationMode") ?: "") }.getOrDefault(d.defaultCalculationMode),
            straightLineFactor = doc.getDouble("straightLineFactor") ?: d.straightLineFactor,
            businessStartHour = (doc.getLong("businessStartHour") ?: d.businessStartHour.toLong()).toInt(),
            businessEndHour = (doc.getLong("businessEndHour") ?: d.businessEndHour.toLong()).toInt(),
            weekdayOpenText = doc.getString("weekdayOpenText") ?: d.weekdayOpenText,
            weekdayCloseText = doc.getString("weekdayCloseText") ?: d.weekdayCloseText,
            saturdayEnabled = doc.getBoolean("saturdayEnabled") ?: d.saturdayEnabled,
            saturdayOpenText = doc.getString("saturdayOpenText") ?: d.saturdayOpenText,
            saturdayCloseText = doc.getString("saturdayCloseText") ?: d.saturdayCloseText,
            sundayEnabled = doc.getBoolean("sundayEnabled") ?: d.sundayEnabled,
            sundayOpenText = doc.getString("sundayOpenText") ?: d.sundayOpenText,
            sundayCloseText = doc.getString("sundayCloseText") ?: d.sundayCloseText,
            autoDetectOffHours = doc.getBoolean("autoDetectOffHours") ?: d.autoDetectOffHours,
            offHoursSurchargeType = runCatching { SurchargeType.valueOf(doc.getString("offHoursSurchargeType") ?: "") }.getOrDefault(d.offHoursSurchargeType),
            offHoursSurchargeValue = doc.getDouble("offHoursSurchargeValue") ?: d.offHoursSurchargeValue,
            holidaySurchargeType = runCatching { SurchargeType.valueOf(doc.getString("holidaySurchargeType") ?: "") }.getOrDefault(d.holidaySurchargeType),
            holidaySurchargeValue = doc.getDouble("holidaySurchargeValue") ?: d.holidaySurchargeValue,
            rainOrHighDemandSurchargeType = runCatching { SurchargeType.valueOf(doc.getString("rainOrHighDemandSurchargeType") ?: "") }.getOrDefault(d.rainOrHighDemandSurchargeType),
            rainOrHighDemandSurchargeValue = doc.getDouble("rainOrHighDemandSurchargeValue") ?: d.rainOrHighDemandSurchargeValue,
            roundingMode = runCatching { RoundingMode.valueOf(doc.getString("roundingMode") ?: "") }.getOrDefault(d.roundingMode),
            defaultShareFormat = runCatching { ShareOutputFormat.valueOf(doc.getString("defaultShareFormat") ?: "") }.getOrDefault(d.defaultShareFormat),
            preferentialThreshold = doc.getDouble("preferentialThreshold") ?: d.preferentialThreshold,
            preferentialDiscountPercent = doc.getDouble("preferentialDiscountPercent") ?: d.preferentialDiscountPercent,
            preferentialAutoPrompt = doc.getBoolean("preferentialAutoPrompt") ?: d.preferentialAutoPrompt,
            customerMessageTemplate = doc.getString("customerMessageTemplate") ?: d.customerMessageTemplate,
            driverDispatchTemplate = doc.getString("driverDispatchTemplate") ?: d.driverDispatchTemplate
        )
    }

    @Suppress("UNCHECKED_CAST")
    private fun docToZones(doc: DocumentSnapshot): List<SpecialZoneRule> {
        val raw = doc.get("zones") as? List<Map<String, Any?>> ?: return localRepo.loadZones()
        return raw.mapIndexed { idx, m ->
            SpecialZoneRule(
                id = (m["id"] as? String)?.ifBlank { "z_$idx" } ?: "z_$idx",
                name = m["name"] as? String ?: "Zona $idx",
                iconEmoji = m["iconEmoji"] as? String ?: "📍",
                basePrice = (m["basePrice"] as? Number)?.toDouble() ?: 100.0,
                centerLat = (m["centerLat"] as? Number)?.toDouble() ?: 12.1560,
                centerLng = (m["centerLng"] as? Number)?.toDouble() ?: -86.3520,
                radiusKm = (m["radiusKm"] as? Number)?.toDouble() ?: 2.5,
                appliesExtraKm = (m["appliesExtraKm"] as? Boolean) ?: true,
                extraKmPrice = (m["extraKmPrice"] as? Number)?.toDouble() ?: 10.0
            )
        }.ifEmpty { localRepo.loadZones() }
    }

    @Suppress("UNCHECKED_CAST")
    private fun docToCatalog(doc: DocumentSnapshot): List<CatalogProductPreset> {
        val raw = doc.get("catalogProducts") as? List<Map<String, Any?>> ?: return defaultCatalogProducts()
        return raw.mapIndexedNotNull { idx, m ->
            val name = (m["name"] as? String)?.trim() ?: ""
            val price = (m["price"] as? Number)?.toDouble() ?: 0.0
            if (name.isNotBlank() && price > 0.0) {
                CatalogProductPreset(
                    id = (m["id"] as? String)?.ifBlank { "prod_$idx" } ?: "prod_$idx",
                    name = name,
                    price = price
                )
            } else null
        }.ifEmpty { defaultCatalogProducts() }
    }
}
