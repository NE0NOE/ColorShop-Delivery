package com.rapiflete.delivery.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.firestore.ListenerRegistration
import com.rapiflete.delivery.data.CloudSyncRepository
import com.rapiflete.delivery.data.PreferencesRepository
import com.rapiflete.delivery.model.ActiveSession
import com.rapiflete.delivery.model.CashPaymentCurrency
import com.rapiflete.delivery.model.CatalogProductPreset
import com.rapiflete.delivery.model.ChangeProvider
import com.rapiflete.delivery.model.CourierDriver
import com.rapiflete.delivery.model.CourierStatus
import com.rapiflete.delivery.model.DistanceCalculationMode
import com.rapiflete.delivery.model.FrozenDestination
import com.rapiflete.delivery.model.GeoCoordinate
import com.rapiflete.delivery.model.LineCurrency
import com.rapiflete.delivery.model.LocationSourceType
import com.rapiflete.delivery.model.OrderComment
import com.rapiflete.delivery.model.OrderStatus
import com.rapiflete.delivery.model.PaymentLine
import com.rapiflete.delivery.model.PaymentLineMethod
import com.rapiflete.delivery.model.PaymentMethodType
import com.rapiflete.delivery.model.QuoteBreakdown
import com.rapiflete.delivery.model.RouteResult
import com.rapiflete.delivery.model.SavedQuoteRecord
import com.rapiflete.delivery.model.SpecialZoneRule
import com.rapiflete.delivery.model.StaffMember
import com.rapiflete.delivery.model.StoreAndPricingConfig
import com.rapiflete.delivery.model.TransferBankType
import com.rapiflete.delivery.model.UserRole
import com.rapiflete.delivery.model.calculateCashChange
import com.rapiflete.delivery.model.calculateMixedPaymentSettlement
import com.rapiflete.delivery.model.calculatePaymentLinesSummary
import com.rapiflete.delivery.model.defaultCatalogProducts
import com.rapiflete.delivery.model.generateRandomAccessToken
import com.rapiflete.delivery.util.LocationParserAndFreezer
import com.rapiflete.delivery.util.RoutingAndFareCalculator
import com.rapiflete.delivery.util.ZoneDetector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.roundToInt

data class DeliveryUiState(
    val config: StoreAndPricingConfig = StoreAndPricingConfig(),
    val inputLinkOrText: String = "",
    val customerNote: String = "",
    val customerPhone: String = "",
    val orderComments: String = "",
    val approximateDeliveryTime: String = "",
    val receiptPhotoUri: String = "",
    val frozenDestination: FrozenDestination? = null,
    val selectedCalculationMode: DistanceCalculationMode = DistanceCalculationMode.OSRM_DRIVING,
    val routeResult: RouteResult? = null,
    val quoteBreakdown: QuoteBreakdown? = null,
    val applyOffHours: Boolean = false,
    val applyHoliday: Boolean = false,
    val applyRainOrDemand: Boolean = false,
    val manualAdjustment: Double = 0.0,
    val customTotalOverride: Double? = null,
    val selectedZone: SpecialZoneRule? = null,
    val suggestedZone: SpecialZoneRule? = null,
    val showZoneConfirmDialog: Boolean = false,
    val isZoneAutoDetected: Boolean = false,
    val selectedPaymentMethod: PaymentMethodType = PaymentMethodType.CASH,
    val selectedTransferBank: TransferBankType = TransferBankType.BAC,
    val isPaymentPendingOnDelivery: Boolean = false,
    val couriers: List<CourierDriver> = emptyList(),
    val selectedCourier: CourierDriver? = null,
    val zones: List<SpecialZoneRule> = emptyList(),
    val catalogProducts: List<CatalogProductPreset> = defaultCatalogProducts(),
    val productAmount: Double = 0.0,
    val productAmountInput: String = "",
    val partialTransferAmount: Double = 0.0,
    val partialTransferAmountInput: String = "",
    val partialCashAmountInput: String = "",
    val cashPaidAmount: Double = 0.0,
    val cashPaidAmountInput: String = "",
    val cashPaidCurrency: CashPaymentCurrency = CashPaymentCurrency.NIO,
    val changeProvider: ChangeProvider = ChangeProvider.STORE,
    val cashPaidNioAmount: Double = 0.0,
    val cashPaidNioInput: String = "",
    val cashPaidUsdAmount: Double = 0.0,
    val cashPaidUsdInput: String = "",
    val isLoadingRouteOrLink: Boolean = false,
    val showPreferentialRateDialog: Boolean = false,
    val suggestedPreferentialRate: Double = 0.0,
    val isPreferentialApplied: Boolean = false,
    val isCurrentQuoteSaved: Boolean = false,
    val statusBannerMessage: String? = null,
    val errorMessage: String? = null,
    val history: List<SavedQuoteRecord> = emptyList(),
    val activeSession: ActiveSession? = null,
    val staffMembers: List<StaffMember> = emptyList(),
    val isCloudConnected: Boolean = false,
    val isAuthLoading: Boolean = false,
    val authErrorMessage: String? = null,
    val usePaymentBlocks: Boolean = false,
    val paymentLines: List<PaymentLine> = emptyList()
) {
    /**
     * Genera el código numérico estructurado del recibo:
     * [Fecha AAAAMMDD] + [Número de Pedido correlativo 2 dígitos, ej. 01] + [Dígito del Motorizado, ej. 1..9 o 0]
     * Ejemplo: 20261105011
     */
    val currentReceiptCode: String
        get() {
            val now = Date()
            val datePart = SimpleDateFormat("yyyyMMdd", Locale.US).format(now)
            val todayIso = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(now)
            val todayCount = history.count { it.dateIso == todayIso }
            val orderNum = todayCount + 1
            val courierIdx = if (selectedCourier != null) {
                val found = couriers.indexOfFirst { it.id == selectedCourier.id }
                if (found >= 0) (found + 1).coerceAtMost(9) else 1
            } else 0
            return "$datePart${String.format(Locale.US, "%02d", orderNum)}$courierIdx"
        }
}

class DeliveryViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = PreferencesRepository(application.applicationContext)
    private val cloudSync = CloudSyncRepository(application.applicationContext, repository)

    private var ordersListener: ListenerRegistration? = null
    private var couriersListener: ListenerRegistration? = null
    private var staffListener: ListenerRegistration? = null
    private var configListener: ListenerRegistration? = null
    private var tokenListener: ListenerRegistration? = null

    private val _uiState = MutableStateFlow(DeliveryUiState())
    val uiState: StateFlow<DeliveryUiState> = _uiState.asStateFlow()

    init {
        val savedConfig = repository.loadConfig()
        val savedHistory = repository.loadHistory()
        val savedCouriers = repository.loadCouriers()
        val savedZones = repository.loadZones()
        val savedCatalog = repository.loadCatalogProducts()
        val savedStaff = repository.loadStaffMembers()
        val savedSession = repository.loadActiveSession()?.takeIf { it.role != UserRole.COURIER }

        _uiState.update {
            it.copy(
                config = savedConfig,
                selectedCalculationMode = savedConfig.defaultCalculationMode,
                frozenDestination = null,
                routeResult = null,
                quoteBreakdown = null,
                couriers = savedCouriers,
                selectedCourier = savedCouriers.firstOrNull(),
                zones = savedZones,
                catalogProducts = savedCatalog,
                history = savedHistory,
                staffMembers = savedStaff,
                activeSession = savedSession,
                isCloudConnected = cloudSync.isCloudAvailable
            )
        }

        if (savedSession != null && cloudSync.isCloudAvailable) {
            viewModelScope.launch {
                val ok = cloudSync.refreshSessionIfCloud(savedSession)
                if (ok) {
                    startCloudSyncListeners(savedSession.accessToken)
                } else {
                    logout()
                    _uiState.update { it.copy(authErrorMessage = "Tu código fue revocado o expiró. Ingresa nuevamente.") }
                }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        stopCloudSyncListeners()
    }

    private fun stopCloudSyncListeners() {
        ordersListener?.remove()
        couriersListener?.remove()
        staffListener?.remove()
        configListener?.remove()
        tokenListener?.remove()
        ordersListener = null
        couriersListener = null
        staffListener = null
        configListener = null
        tokenListener = null
    }

    private fun startCloudSyncListeners(tokenCode: String) {
        stopCloudSyncListeners()
        if (!cloudSync.isCloudAvailable) return

        ordersListener = cloudSync.observeStoreOrders { cloudOrders ->
            repository.saveHistory(cloudOrders)
            _uiState.update { it.copy(history = cloudOrders) }
        }
        couriersListener = cloudSync.observeCouriers { cloudCouriers ->
            repository.saveCouriers(cloudCouriers)
            _uiState.update { state ->
                val currentSel = state.selectedCourier?.let { sel -> cloudCouriers.find { it.id == sel.id } }
                    ?: cloudCouriers.firstOrNull()
                state.copy(couriers = cloudCouriers, selectedCourier = currentSel)
            }
        }
        staffListener = cloudSync.observeStaff { cloudStaff ->
            repository.saveStaffMembers(cloudStaff)
            _uiState.update { it.copy(staffMembers = cloudStaff) }
        }
        configListener = cloudSync.observeStoreConfig { cfg, zones, catalog ->
            repository.saveConfig(cfg)
            repository.saveZones(zones)
            repository.saveCatalogProducts(catalog)
            _uiState.update { state ->
                state.copy(
                    config = cfg,
                    zones = zones,
                    catalogProducts = catalog
                ).recalculateQuote()
            }
        }
        tokenListener = cloudSync.observeTokenValidity(tokenCode) {
            logout()
            _uiState.update { it.copy(authErrorMessage = "Tu código de acceso fue revocado desde Administración.") }
        }
    }

    fun loginWithToken(code: String) {
        if (_uiState.value.isAuthLoading) return
        viewModelScope.launch {
            _uiState.update { it.copy(isAuthLoading = true, authErrorMessage = null) }
            val result = cloudSync.loginWithToken(code, isDriverApp = false)
            result.fold(
                onSuccess = { session ->
                    _uiState.update {
                        it.copy(
                            activeSession = session,
                            isAuthLoading = false,
                            authErrorMessage = null,
                            isCloudConnected = cloudSync.isCloudAvailable
                        )
                    }
                    if (cloudSync.isCloudAvailable) {
                        startCloudSyncListeners(session.accessToken)
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isAuthLoading = false,
                            authErrorMessage = err.message ?: "No se pudo validar el código."
                        )
                    }
                }
            )
        }
    }

    fun logout() {
        stopCloudSyncListeners()
        repository.saveActiveSession(null)
        _uiState.update { it.copy(activeSession = null, authErrorMessage = null) }
    }

    fun onInputTextChanged(newText: String) {
        _uiState.update { it.copy(inputLinkOrText = newText, errorMessage = null) }
    }

    fun dismissErrorMessage() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    fun clearCurrentQuoteAndInputs() {
        _uiState.update {
            it.copy(
                inputLinkOrText = "",
                customerNote = "",
                customerPhone = "",
                orderComments = "",
                approximateDeliveryTime = "",
                receiptPhotoUri = "",
                productAmount = 0.0,
                productAmountInput = "",
                partialTransferAmount = 0.0,
                partialTransferAmountInput = "",
                partialCashAmountInput = "",
                cashPaidAmount = 0.0,
                cashPaidAmountInput = "",
                cashPaidCurrency = CashPaymentCurrency.NIO,
                changeProvider = ChangeProvider.STORE,
                cashPaidNioAmount = 0.0,
                cashPaidNioInput = "",
                cashPaidUsdAmount = 0.0,
                cashPaidUsdInput = "",
                manualAdjustment = 0.0,
                customTotalOverride = null,
                frozenDestination = null,
                routeResult = null,
                quoteBreakdown = null,
                errorMessage = null,
                statusBannerMessage = null,
                isCurrentQuoteSaved = false,
                isPreferentialApplied = false,
                showPreferentialRateDialog = false,
                selectedZone = null,
                suggestedZone = null,
                showZoneConfirmDialog = false,
                isPaymentPendingOnDelivery = false,
                usePaymentBlocks = false,
                paymentLines = emptyList()
            )
        }
    }

    fun onCustomerNoteChanged(newNote: String) {
        _uiState.update { it.copy(customerNote = newNote) }
    }

    fun onCustomerPhoneChanged(newPhone: String) {
        _uiState.update { it.copy(customerPhone = newPhone) }
    }

    fun onProductAmountChanged(newInput: String) {
        val parsed = newInput.replace(",", ".").trim().toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
        _uiState.update { state -> applyProductAmount(state, newInput, parsed) }
    }

    fun addCatalogProductToOrder(price: Double) {
        val safeAdd = price.coerceAtLeast(0.0)
        if (safeAdd <= 0.0) return
        _uiState.update { state ->
            val nextAmount = kotlin.math.round((state.productAmount + safeAdd) * 100.0) / 100.0
            applyProductAmount(state, formatCleanAmount(nextAmount), nextAmount)
        }
    }

    private fun applyProductAmount(
        state: DeliveryUiState,
        newInput: String,
        parsed: Double
    ): DeliveryUiState {
        val deliveryFee = state.quoteBreakdown?.effectiveTotal ?: 0.0
        val grandTotal = (parsed + deliveryFee).coerceAtLeast(0.0)
        val clampedTransfer = if (state.selectedPaymentMethod == PaymentMethodType.MIXED && grandTotal > 0.0) {
            state.partialTransferAmount.coerceIn(0.0, grandTotal)
        } else {
            state.partialTransferAmount
        }
        val cashRemaining = (grandTotal - clampedTransfer).coerceAtLeast(0.0)
        return state.copy(
            productAmountInput = newInput,
            productAmount = parsed,
            partialTransferAmount = clampedTransfer,
            partialCashAmountInput = if (state.selectedPaymentMethod == PaymentMethodType.MIXED && grandTotal > 0.0) {
                formatCleanAmount(cashRemaining)
            } else state.partialCashAmountInput
        )
    }

    fun addCatalogProduct(name: String, price: Double) {
        val cleanName = name.trim()
        if (cleanName.isBlank() || price <= 0.0) return
        val newItem = CatalogProductPreset(
            id = UUID.randomUUID().toString(),
            name = cleanName,
            price = kotlin.math.round(price * 100.0) / 100.0
        )
        val updated = _uiState.value.catalogProducts + newItem
        repository.saveCatalogProducts(updated)
        _uiState.update { it.copy(catalogProducts = updated) }
        syncConfigToCloud()
    }

    fun updateCatalogProduct(item: CatalogProductPreset) {
        val cleanName = item.name.trim()
        if (cleanName.isBlank() || item.price <= 0.0) return
        val normalized = item.copy(
            name = cleanName,
            price = kotlin.math.round(item.price * 100.0) / 100.0
        )
        val updated = _uiState.value.catalogProducts.map { if (it.id == normalized.id) normalized else it }
        repository.saveCatalogProducts(updated)
        _uiState.update { it.copy(catalogProducts = updated) }
        syncConfigToCloud()
    }

    fun deleteCatalogProduct(id: String) {
        val updated = _uiState.value.catalogProducts.filterNot { it.id == id }
        repository.saveCatalogProducts(updated)
        _uiState.update { it.copy(catalogProducts = updated) }
        syncConfigToCloud()
    }

    fun resetCatalogProductsToDefault() {
        val defaults = defaultCatalogProducts()
        repository.saveCatalogProducts(defaults)
        _uiState.update { it.copy(catalogProducts = defaults) }
        syncConfigToCloud()
    }

    private fun syncConfigToCloud() {
        val st = _uiState.value
        viewModelScope.launch {
            cloudSync.saveStoreConfig(st.config, st.zones, st.catalogProducts)
        }
    }

    fun onOrderCommentsChanged(newComments: String) {
        _uiState.update { it.copy(orderComments = newComments) }
    }

    fun onApproximateDeliveryTimeChanged(newTime: String) {
        _uiState.update { it.copy(approximateDeliveryTime = newTime) }
    }

    fun onReceiptPhotoSelected(uriString: String) {
        _uiState.update { it.copy(receiptPhotoUri = uriString) }
    }

    fun selectCourier(courier: CourierDriver) {
        _uiState.update { it.copy(selectedCourier = courier) }
    }

    fun updateCourierVisibilityFlags(
        courierId: String,
        includeName: Boolean,
        includePhone: Boolean
    ) {
        val updated = _uiState.value.couriers.map { c ->
            if (c.id == courierId) {
                c.copy(
                    includeNameInCustomerMessage = includeName,
                    includePhoneInCustomerMessage = includePhone
                )
            } else {
                c
            }
        }
        repository.saveCouriers(updated)
        _uiState.update { state ->
            val updatedSelected = updated.find { it.id == state.selectedCourier?.id } ?: updated.firstOrNull()
            state.copy(
                couriers = updated,
                selectedCourier = updatedSelected
            )
        }
        updated.find { it.id == courierId }?.let { c ->
            viewModelScope.launch { cloudSync.upsertCourier(c, syncAccessToken = false) }
        }
    }

    fun updateCourier(courier: CourierDriver) {
        val previous = _uiState.value.couriers.find { it.id == courier.id }
        val updated = _uiState.value.couriers.map {
            if (it.id == courier.id) courier else it
        }
        repository.saveCouriers(updated)
        _uiState.update { state ->
            val updatedSelected = if (state.selectedCourier?.id == courier.id) {
                courier
            } else {
                state.selectedCourier ?: updated.firstOrNull()
            }
            state.copy(
                couriers = updated,
                selectedCourier = updatedSelected
            )
        }
        val tokenChanged = previous == null ||
            previous.accessToken != courier.accessToken ||
            previous.tokenActive != courier.tokenActive ||
            previous.name != courier.name
        viewModelScope.launch {
            cloudSync.upsertCourier(
                courier = courier,
                previousToken = previous?.accessToken,
                syncAccessToken = tokenChanged
            )
        }
    }

    fun deleteCourier(courierId: String) {
        val target = _uiState.value.couriers.find { it.id == courierId }
        val updated = _uiState.value.couriers.filterNot { it.id == courierId }
        repository.saveCouriers(updated)
        _uiState.update { state ->
            val updatedSelected = if (state.selectedCourier?.id == courierId) {
                updated.firstOrNull()
            } else {
                state.selectedCourier
            }
            state.copy(
                couriers = updated,
                selectedCourier = updatedSelected
            )
        }
        if (target != null) {
            viewModelScope.launch { cloudSync.deleteCourier(target) }
        }
    }

    fun regenerateCourierToken(courierId: String) {
        val existingTokens = (_uiState.value.couriers.map { it.accessToken } +
            _uiState.value.staffMembers.map { it.accessToken }).toSet()
        val current = _uiState.value.couriers.find { it.id == courierId } ?: return
        val newToken = generateRandomAccessToken(existingTokens)
        val updatedCourier = current.copy(accessToken = newToken, tokenActive = true)
        updateCourier(updatedCourier)
    }

    fun toggleCourierTokenActive(courierId: String) {
        val current = _uiState.value.couriers.find { it.id == courierId } ?: return
        updateCourier(current.copy(tokenActive = !current.tokenActive))
    }

    fun addStaffMember(name: String, role: UserRole) {
        val cleanName = name.trim().ifBlank { return }
        val existingTokens = (_uiState.value.couriers.map { it.accessToken } +
            _uiState.value.staffMembers.map { it.accessToken }).toSet()
        val member = StaffMember(
            id = "staff_${UUID.randomUUID().toString().take(8)}",
            name = cleanName,
            role = if (role == UserRole.COURIER) UserRole.DISPATCHER else role,
            accessToken = generateRandomAccessToken(existingTokens),
            active = true
        )
        val updated = _uiState.value.staffMembers + member
        repository.saveStaffMembers(updated)
        _uiState.update { it.copy(staffMembers = updated) }
        viewModelScope.launch { cloudSync.upsertStaff(member) }
    }

    fun regenerateStaffToken(staffId: String) {
        val current = _uiState.value.staffMembers.find { it.id == staffId } ?: return
        val existingTokens = (_uiState.value.couriers.map { it.accessToken } +
            _uiState.value.staffMembers.map { it.accessToken }).toSet()
        val updatedMember = current.copy(accessToken = generateRandomAccessToken(existingTokens), active = true)
        val updated = _uiState.value.staffMembers.map { if (it.id == staffId) updatedMember else it }
        repository.saveStaffMembers(updated)
        _uiState.update { it.copy(staffMembers = updated) }
        viewModelScope.launch { cloudSync.upsertStaff(updatedMember, previousToken = current.accessToken) }
    }

    fun toggleStaffActive(staffId: String) {
        val current = _uiState.value.staffMembers.find { it.id == staffId } ?: return
        if (current.accessToken == _uiState.value.activeSession?.accessToken) return
        val updatedMember = current.copy(active = !current.active)
        val updated = _uiState.value.staffMembers.map { if (it.id == staffId) updatedMember else it }
        repository.saveStaffMembers(updated)
        _uiState.update { it.copy(staffMembers = updated) }
        viewModelScope.launch { cloudSync.upsertStaff(updatedMember) }
    }

    fun deleteStaffMember(staffId: String) {
        val current = _uiState.value.staffMembers.find { it.id == staffId } ?: return
        if (current.accessToken == _uiState.value.activeSession?.accessToken) return
        val updated = _uiState.value.staffMembers.filterNot { it.id == staffId }
        repository.saveStaffMembers(updated)
        _uiState.update { it.copy(staffMembers = updated) }
        viewModelScope.launch { cloudSync.deleteStaff(current) }
    }

    fun enablePaymentBlocksMode() {
        _uiState.update { state ->
            val deliveryFee = state.quoteBreakdown?.effectiveTotal ?: 0.0
            val grandTotal = (state.productAmount + deliveryFee).coerceAtLeast(0.0)
            val initialLines = if (state.paymentLines.isNotEmpty()) {
                state.paymentLines
            } else {
                buildInitialPaymentLinesFromState(state, grandTotal)
            }
            state.copy(
                usePaymentBlocks = true,
                paymentLines = initialLines
            )
        }
    }

    fun disablePaymentBlocksMode() {
        _uiState.update { it.copy(usePaymentBlocks = false, paymentLines = emptyList()) }
    }

    fun addPaymentLine(prefillRemaining: Boolean = true) {
        _uiState.update { state ->
            val deliveryFee = state.quoteBreakdown?.effectiveTotal ?: 0.0
            val summary = calculatePaymentLinesSummary(
                lines = state.paymentLines,
                productAmount = state.productAmount,
                deliveryFee = deliveryFee,
                baseCurrencySymbol = state.config.currencySymbol,
                exchangeRate = state.config.usdExchangeRate
            )
            val initialAmount = if (prefillRemaining && summary.remainingBase > 0.009) {
                summary.remainingBase
            } else {
                0.0
            }
            val newLine = PaymentLine(
                id = UUID.randomUUID().toString(),
                method = PaymentLineMethod.CASH,
                currency = if (state.config.currencySymbol.trim() == "$") LineCurrency.USD else LineCurrency.NIO,
                amountInLineCurrency = initialAmount,
                bank = state.selectedTransferBank,
                changeProvider = ChangeProvider.STORE
            )
            state.copy(
                usePaymentBlocks = true,
                paymentLines = state.paymentLines + newLine
            )
        }
    }

    fun updatePaymentLine(updatedLine: PaymentLine) {
        _uiState.update { state ->
            state.copy(
                paymentLines = state.paymentLines.map { if (it.id == updatedLine.id) updatedLine else it }
            )
        }
    }

    fun removePaymentLine(lineId: String) {
        _uiState.update { state ->
            val next = state.paymentLines.filterNot { it.id == lineId }
            state.copy(
                paymentLines = next,
                usePaymentBlocks = next.isNotEmpty()
            )
        }
    }

    private fun buildInitialPaymentLinesFromState(state: DeliveryUiState, grandTotal: Double): List<PaymentLine> {
        val baseLineCurrency = if (state.config.currencySymbol.trim() == "$") LineCurrency.USD else LineCurrency.NIO
        return when (state.selectedPaymentMethod) {
            PaymentMethodType.TRANSFER -> listOf(
                PaymentLine(
                    method = PaymentLineMethod.TRANSFER,
                    currency = baseLineCurrency,
                    amountInLineCurrency = grandTotal,
                    bank = state.selectedTransferBank,
                    isPendingOnDelivery = state.isPaymentPendingOnDelivery
                )
            )
            PaymentMethodType.POS -> listOf(
                PaymentLine(
                    method = PaymentLineMethod.POS,
                    currency = baseLineCurrency,
                    amountInLineCurrency = grandTotal,
                    isPendingOnDelivery = state.isPaymentPendingOnDelivery
                )
            )
            PaymentMethodType.MIXED -> {
                val transferAmt = state.partialTransferAmount.coerceIn(0.0, grandTotal)
                val cashAmt = (grandTotal - transferAmt).coerceAtLeast(0.0)
                val lines = mutableListOf<PaymentLine>()
                if (transferAmt > 0.009) {
                    lines.add(
                        PaymentLine(
                            method = PaymentLineMethod.TRANSFER,
                            currency = baseLineCurrency,
                            amountInLineCurrency = transferAmt,
                            bank = state.selectedTransferBank,
                            isPendingOnDelivery = state.isPaymentPendingOnDelivery
                        )
                    )
                }
                if (cashAmt > 0.009 || lines.isEmpty()) {
                    lines.add(
                        PaymentLine(
                            method = PaymentLineMethod.CASH,
                            currency = baseLineCurrency,
                            amountInLineCurrency = cashAmt,
                            changeProvider = state.changeProvider
                        )
                    )
                }
                lines
            }
            PaymentMethodType.CASH -> {
                listOf(
                    PaymentLine(
                        method = PaymentLineMethod.CASH,
                        currency = if (state.cashPaidCurrency == CashPaymentCurrency.USD) LineCurrency.USD else baseLineCurrency,
                        amountInLineCurrency = if (state.cashPaidCurrency == CashPaymentCurrency.USD && state.config.usdExchangeRate > 0.0 && baseLineCurrency == LineCurrency.NIO) {
                            kotlin.math.round((grandTotal / state.config.usdExchangeRate) * 100.0) / 100.0
                        } else grandTotal,
                        cashTenderedInLineCurrency = if (state.cashPaidCurrency == CashPaymentCurrency.USD) state.cashPaidUsdAmount else state.cashPaidAmount,
                        changeProvider = state.changeProvider
                    )
                )
            }
        }
    }

    fun selectPaymentMethod(method: PaymentMethodType) {
        val pending = when (method) {
            PaymentMethodType.CASH -> true
            PaymentMethodType.POS -> true
            PaymentMethodType.TRANSFER -> false
            PaymentMethodType.MIXED -> false
        }
        _uiState.update { state ->
            val deliveryFee = state.quoteBreakdown?.effectiveTotal ?: 0.0
            val grandTotal = state.productAmount + deliveryFee
            // Si elige MIXED y aún no tiene monto transferido, si hay mercadería pre-sugerir el monto de mercadería (caso común: mercadería por transferencia + envío en efectivo)
            val initialTransfer = if (method == PaymentMethodType.MIXED && state.partialTransferAmount <= 0.0 && state.productAmount > 0.0) {
                state.productAmount
            } else {
                state.partialTransferAmount.coerceIn(0.0, grandTotal.coerceAtLeast(0.0))
            }
            val cashRemaining = (grandTotal - initialTransfer).coerceAtLeast(0.0)
            val clearCashPaid = method == PaymentMethodType.TRANSFER || method == PaymentMethodType.POS
            state.copy(
                selectedPaymentMethod = method,
                isPaymentPendingOnDelivery = pending,
                partialTransferAmount = if (method == PaymentMethodType.MIXED) initialTransfer else state.partialTransferAmount,
                partialTransferAmountInput = if (method == PaymentMethodType.MIXED && initialTransfer > 0.0) formatCleanAmount(initialTransfer) else state.partialTransferAmountInput,
                partialCashAmountInput = if (method == PaymentMethodType.MIXED && grandTotal > 0.0) formatCleanAmount(cashRemaining) else state.partialCashAmountInput,
                cashPaidAmount = if (clearCashPaid) 0.0 else state.cashPaidAmount,
                cashPaidAmountInput = if (clearCashPaid) "" else state.cashPaidAmountInput,
                cashPaidNioAmount = if (clearCashPaid) 0.0 else state.cashPaidNioAmount,
                cashPaidNioInput = if (clearCashPaid) "" else state.cashPaidNioInput,
                cashPaidUsdAmount = if (clearCashPaid) 0.0 else state.cashPaidUsdAmount,
                cashPaidUsdInput = if (clearCashPaid) "" else state.cashPaidUsdInput
            )
        }
    }

    fun onCashPaidAmountChanged(newInput: String) {
        val clean = newInput.replace(",", ".").trim()
        val parsed = clean.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
        _uiState.update { state ->
            state.copy(
                cashPaidAmountInput = newInput,
                cashPaidAmount = parsed
            )
        }
    }

    fun onCashPaidNioAmountChanged(newInput: String) {
        val clean = newInput.replace(",", ".").trim()
        val parsed = clean.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
        _uiState.update { state ->
            state.copy(
                cashPaidNioInput = newInput,
                cashPaidNioAmount = parsed
            )
        }
    }

    fun onCashPaidUsdAmountChanged(newInput: String) {
        val clean = newInput.replace(",", ".").trim()
        val parsed = clean.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
        _uiState.update { state ->
            state.copy(
                cashPaidUsdInput = newInput,
                cashPaidUsdAmount = parsed
            )
        }
    }

    fun selectCashPaidCurrency(currency: CashPaymentCurrency) {
        _uiState.update { state ->
            if (state.cashPaidCurrency == currency) state
            else state.copy(
                cashPaidCurrency = currency,
                cashPaidAmount = 0.0,
                cashPaidAmountInput = "",
                cashPaidNioAmount = 0.0,
                cashPaidNioInput = "",
                cashPaidUsdAmount = 0.0,
                cashPaidUsdInput = ""
            )
        }
    }

    fun selectChangeProvider(provider: ChangeProvider) {
        _uiState.update { it.copy(changeProvider = provider) }
    }

    fun clearCashPaidDetails() {
        _uiState.update {
            it.copy(
                cashPaidAmount = 0.0,
                cashPaidAmountInput = "",
                cashPaidNioAmount = 0.0,
                cashPaidNioInput = "",
                cashPaidUsdAmount = 0.0,
                cashPaidUsdInput = ""
            )
        }
    }

    fun onPartialTransferAmountChanged(newInput: String) {
        val clean = newInput.replace(",", ".").trim()
        val parsed = clean.toDoubleOrNull() ?: 0.0
        _uiState.update { state ->
            val deliveryFee = state.quoteBreakdown?.effectiveTotal ?: 0.0
            val grandTotal = (state.productAmount + deliveryFee).coerceAtLeast(0.0)
            val clampedTransfer = if (grandTotal > 0.0) parsed.coerceIn(0.0, grandTotal) else parsed.coerceAtLeast(0.0)
            val cashRemaining = (grandTotal - clampedTransfer).coerceAtLeast(0.0)
            state.copy(
                partialTransferAmountInput = newInput,
                partialTransferAmount = clampedTransfer,
                partialCashAmountInput = if (grandTotal > 0.0) formatCleanAmount(cashRemaining) else ""
            )
        }
    }

    fun onPartialCashAmountChanged(newInput: String) {
        val clean = newInput.replace(",", ".").trim()
        val parsed = clean.toDoubleOrNull() ?: 0.0
        _uiState.update { state ->
            val deliveryFee = state.quoteBreakdown?.effectiveTotal ?: 0.0
            val grandTotal = (state.productAmount + deliveryFee).coerceAtLeast(0.0)
            val clampedCash = if (grandTotal > 0.0) parsed.coerceIn(0.0, grandTotal) else parsed.coerceAtLeast(0.0)
            val transferPortion = (grandTotal - clampedCash).coerceAtLeast(0.0)
            state.copy(
                partialCashAmountInput = newInput,
                partialTransferAmount = transferPortion,
                partialTransferAmountInput = if (grandTotal > 0.0) formatCleanAmount(transferPortion) else ""
            )
        }
    }

    private fun formatCleanAmount(amount: Double): String {
        return if (amount % 1.0 == 0.0) {
            String.format(Locale.US, "%.0f", amount)
        } else {
            String.format(Locale.US, "%.2f", amount)
        }
    }

    fun setPaymentPendingOnDelivery(pending: Boolean) {
        _uiState.update { it.copy(isPaymentPendingOnDelivery = pending) }
    }

    fun selectTransferBank(bank: TransferBankType) {
        _uiState.update { it.copy(selectedTransferBank = bank) }
    }

    fun selectSpecialZone(zone: SpecialZoneRule?) {
        _uiState.update { state ->
            state.copy(
                selectedZone = zone,
                suggestedZone = if (zone != null) null else state.suggestedZone,
                showZoneConfirmDialog = false,
                isZoneAutoDetected = false,
                customTotalOverride = null
            ).recalculateQuote()
        }
    }

    fun confirmSuggestedZone() {
        _uiState.update { state ->
            val zoneToApply = state.suggestedZone ?: return@update state.copy(showZoneConfirmDialog = false)
            state.copy(
                selectedZone = zoneToApply,
                showZoneConfirmDialog = false,
                isZoneAutoDetected = true,
                customTotalOverride = null
            ).recalculateQuote()
        }
    }

    fun dismissZoneConfirmDialog() {
        _uiState.update { state ->
            state.copy(showZoneConfirmDialog = false)
        }
    }

    fun openZoneConfirmDialog() {
        _uiState.update { state ->
            if (state.suggestedZone != null) {
                state.copy(showZoneConfirmDialog = true)
            } else {
                state
            }
        }
    }

    fun setCustomTotalOverride(amount: Double?) {
        _uiState.update { state ->
            val currentQuote = state.quoteBreakdown
            state.copy(
                customTotalOverride = amount,
                isPreferentialApplied = if (amount == null) false else state.isPreferentialApplied,
                quoteBreakdown = currentQuote?.copy(customTotalOverride = amount)
            )
        }
    }

    fun dismissPreferentialRateDialog() {
        _uiState.update { it.copy(showPreferentialRateDialog = false) }
    }

    fun openPreferentialRateDialog() {
        _uiState.update { state ->
            val total = state.quoteBreakdown?.finalRoundedTotal ?: 0.0
            val cfg = state.config
            val suggested = if (total > 0.0) {
                RoutingAndFareCalculator.calculatePreferentialFare(
                    calculatedTotal = total,
                    threshold = cfg.preferentialThreshold,
                    discountPercent = cfg.preferentialDiscountPercent,
                    roundingMode = cfg.roundingMode
                )
            } else 0.0
            state.copy(
                suggestedPreferentialRate = suggested,
                showPreferentialRateDialog = true
            )
        }
    }

    fun applyPreferentialRate(customAmount: Double? = null) {
        _uiState.update { state ->
            val currentQuote = state.quoteBreakdown
            val amountToApply = customAmount ?: state.suggestedPreferentialRate
            state.copy(
                customTotalOverride = amountToApply,
                isPreferentialApplied = true,
                showPreferentialRateDialog = false,
                quoteBreakdown = currentQuote?.copy(customTotalOverride = amountToApply)
            )
        }
    }

    fun removePreferentialRate() {
        _uiState.update { state ->
            val currentQuote = state.quoteBreakdown
            state.copy(
                customTotalOverride = null,
                isPreferentialApplied = false,
                showPreferentialRateDialog = false,
                quoteBreakdown = currentQuote?.copy(customTotalOverride = null)
            )
        }
    }

    fun addCourier(
        name: String,
        phone: String,
        documentId: String,
        vehicleType: String,
        plate: String,
        shift: String,
        includeNameInMsg: Boolean = true,
        includePhoneInMsg: Boolean = true
    ) {
        val cleanName = name.trim().ifBlank { "Nuevo Repartidor" }
        val words = cleanName.split(" ").filter { it.isNotBlank() }
        val initials = if (words.size >= 2) {
            "${words[0].first().uppercaseChar()}${words[1].first().uppercaseChar()}"
        } else {
            cleanName.take(2).uppercase(Locale.getDefault())
        }

        val existingTokens = (_uiState.value.couriers.map { it.accessToken } +
            _uiState.value.staffMembers.map { it.accessToken }).toSet()

        val newCourier = CourierDriver(
            id = UUID.randomUUID().toString(),
            name = cleanName,
            initials = initials,
            badgeTag = "Nuevo",
            vehicleType = vehicleType,
            vehicleModel = vehicleType,
            plate = plate.trim().ifBlank { "M-00000" }.uppercase(Locale.getDefault()),
            phone = phone.trim().ifBlank { "8800-0000" },
            documentId = documentId.trim().uppercase(Locale.getDefault()),
            shift = shift,
            rating = 5.0,
            status = CourierStatus.AVAILABLE,
            statusDetail = "Disponible en tienda matriz",
            includeNameInCustomerMessage = includeNameInMsg,
            includePhoneInCustomerMessage = includePhoneInMsg,
            accessToken = generateRandomAccessToken(existingTokens),
            tokenActive = true
        )

        val updated = listOf(newCourier) + _uiState.value.couriers
        repository.saveCouriers(updated)
        _uiState.update {
            it.copy(
                couriers = updated,
                selectedCourier = newCourier,
                statusBannerMessage = null
            )
        }
        viewModelScope.launch { cloudSync.upsertCourier(newCourier) }
    }

    fun addSpecialZone(
        name: String,
        basePrice: Double,
        centerLat: Double,
        centerLng: Double,
        radiusKm: Double,
        appliesExtraKm: Boolean,
        extraKmPrice: Double
    ) {
        val cleanName = name.trim()
        if (cleanName.isBlank()) return
        val newZone = SpecialZoneRule(
            id = UUID.randomUUID().toString(),
            name = cleanName,
            iconEmoji = "📍",
            basePrice = basePrice,
            centerLat = centerLat,
            centerLng = centerLng,
            radiusKm = radiusKm.coerceAtLeast(0.2),
            appliesExtraKm = appliesExtraKm,
            extraKmPrice = extraKmPrice.coerceAtLeast(0.0)
        )
        val updated = _uiState.value.zones + newZone
        repository.saveZones(updated)
        _uiState.update { it.copy(zones = updated).recalculateQuote() }
        syncConfigToCloud()
    }

    fun updateSpecialZone(updatedZone: SpecialZoneRule) {
        val cleanName = updatedZone.name.trim()
        if (cleanName.isBlank()) return
        val normalized = updatedZone.copy(
            name = cleanName,
            radiusKm = updatedZone.radiusKm.coerceAtLeast(0.2),
            extraKmPrice = updatedZone.extraKmPrice.coerceAtLeast(0.0)
        )
        val updated = _uiState.value.zones.map { if (it.id == normalized.id) normalized else it }
        repository.saveZones(updated)
        _uiState.update { state ->
            val nextSelected = if (state.selectedZone?.id == normalized.id) normalized else state.selectedZone
            val nextSuggested = if (state.suggestedZone?.id == normalized.id) normalized else state.suggestedZone
            state.copy(
                zones = updated,
                selectedZone = nextSelected,
                suggestedZone = nextSuggested
            ).recalculateQuote()
        }
        syncConfigToCloud()
    }

    fun deleteSpecialZone(id: String) {
        val updated = _uiState.value.zones.filterNot { it.id == id }
        repository.saveZones(updated)
        _uiState.update { state ->
            val nextSelected = if (state.selectedZone?.id == id) null else state.selectedZone
            val nextSuggested = if (state.suggestedZone?.id == id) null else state.suggestedZone
            state.copy(
                zones = updated,
                selectedZone = nextSelected,
                suggestedZone = nextSuggested,
                showZoneConfirmDialog = if (nextSuggested == null) false else state.showZoneConfirmDialog
            ).recalculateQuote()
        }
        syncConfigToCloud()
    }

    fun processAndFreezeLocationInput(rawText: String, fromExternalIntent: Boolean = false) {
        val clean = rawText.trim()
        if (clean.isEmpty()) {
            _uiState.update {
                it.copy(errorMessage = "Pega un enlace de ubicación de WhatsApp/Maps, Plus Code o dirección.")
            }
            return
        }

        // Si el mensaje compartido trae un número telefónico de Nicaragua, extraerlo automáticamente
        val detectedPhone = LocationParserAndFreezer.extractPhoneNumberFromText(clean)

        _uiState.update {
            it.copy(
                inputLinkOrText = clean,
                customerPhone = if (!detectedPhone.isNullOrBlank() && it.customerPhone.isBlank()) detectedPhone else it.customerPhone,
                isLoadingRouteOrLink = true,
                errorMessage = null,
                statusBannerMessage = null
            )
        }

        viewModelScope.launch {
            val cfg = _uiState.value.config
            val parseResult = LocationParserAndFreezer.resolveAndFreezeInput(
                rawInput = clean,
                referenceLat = cfg.storeLat,
                referenceLng = cfg.storeLng
            )

            parseResult.fold(
                onSuccess = { frozenDest ->
                    computeRouteAndQuoteForDestination(
                        destination = frozenDest,
                        bannerMsg = null
                    )
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isLoadingRouteOrLink = false,
                            statusBannerMessage = null,
                            errorMessage = err.message ?: "No se pudo interpretar la ubicación."
                        )
                    }
                }
            )
        }
    }

    fun onMapDestinationSelected(lat: Double, lng: Double, freezeImmediately: Boolean = true) {
        val coord = GeoCoordinate(lat, lng)
        val initialDest = FrozenDestination(
            coordinate = coord,
            label = "Punto seleccionado en mapa",
            sourceRawText = coord.format(6),
            capturedAtTime = LocationParserAndFreezer.currentTimeFormatted(),
            isFrozen = freezeImmediately,
            sourceType = LocationSourceType.MAP_TAP
        )

        viewModelScope.launch {
            computeRouteAndQuoteForDestination(
                destination = initialDest,
                bannerMsg = null
            )
            // Intentar enriquecer nombre de lugar en segundo plano con geocodificación inversa
            val reverse = LocationParserAndFreezer.reverseGeocodeWithNominatim(lat, lng)
            if (reverse?.formattedLabel != null) {
                val updatedDest = initialDest.copy(
                    label = reverse.formattedLabel,
                    detectedZoneMunicipality = reverse.townOrMunicipality
                )
                computeRouteAndQuoteForDestination(
                    destination = updatedDest,
                    bannerMsg = null
                )
            }
        }
    }

    fun toggleFreezeLock() {
        val current = _uiState.value.frozenDestination ?: return
        val nowFrozen = !current.isFrozen
        val updated = current.copy(
            isFrozen = nowFrozen,
            capturedAtTime = if (nowFrozen) LocationParserAndFreezer.currentTimeFormatted() else current.capturedAtTime
        )
        _uiState.update {
            it.copy(
                frozenDestination = updated,
                statusBannerMessage = null
            )
        }
    }

    fun setCalculationMode(mode: DistanceCalculationMode) {
        _uiState.update { state ->
            state.copy(selectedCalculationMode = mode, customTotalOverride = null).recalculateQuote()
        }
    }

    fun toggleOffHours(enabled: Boolean) {
        _uiState.update { state ->
            state.copy(applyOffHours = enabled, customTotalOverride = null).recalculateQuote()
        }
    }

    fun toggleHoliday(enabled: Boolean) {
        _uiState.update { state ->
            state.copy(applyHoliday = enabled, customTotalOverride = null).recalculateQuote()
        }
    }

    fun toggleRainOrDemand(enabled: Boolean) {
        _uiState.update { state ->
            state.copy(applyRainOrDemand = enabled, customTotalOverride = null).recalculateQuote()
        }
    }

    fun adjustManualExtra(delta: Double) {
        _uiState.update { state ->
            val next = state.manualAdjustment + delta
            state.copy(manualAdjustment = next, customTotalOverride = null).recalculateQuote()
        }
    }

    fun setManualExtraValue(amount: Double) {
        _uiState.update { state ->
            state.copy(manualAdjustment = amount, customTotalOverride = null).recalculateQuote()
        }
    }

    fun resetManualExtra() {
        _uiState.update { state ->
            state.copy(manualAdjustment = 0.0, customTotalOverride = null).recalculateQuote()
        }
    }

    fun updateStoreAndPricingConfig(newConfig: StoreAndPricingConfig) {
        repository.saveConfig(newConfig)
        _uiState.update { state ->
            state.copy(
                config = newConfig,
                selectedCalculationMode = newConfig.defaultCalculationMode,
                customTotalOverride = null,
                statusBannerMessage = null
            ).recalculateQuote()
        }
        syncConfigToCloud()
    }

    fun saveCurrentQuoteToHistory(): Boolean {
        val state = _uiState.value
        val dest = state.frozenDestination ?: return false
        val quote = state.quoteBreakdown ?: return false
        val courier = state.selectedCourier ?: state.couriers.firstOrNull()
        val deliveryFee = quote.effectiveTotal
        val productAmt = state.productAmount
        val totalAmount = productAmt + deliveryFee

        val useBlocks = state.usePaymentBlocks && state.paymentLines.isNotEmpty()
        val blocksSummary = if (useBlocks) {
            calculatePaymentLinesSummary(
                lines = state.paymentLines,
                productAmount = productAmt,
                deliveryFee = deliveryFee,
                baseCurrencySymbol = state.config.currencySymbol,
                exchangeRate = state.config.usdExchangeRate
            )
        } else null

        val effectiveMethod = blocksSummary?.derivedPaymentMethod ?: state.selectedPaymentMethod
        val effectiveBank = blocksSummary?.primaryBank ?: state.selectedTransferBank
        val effectivePendingOnDelivery = blocksSummary?.hasPendingOnDelivery ?: state.isPaymentPendingOnDelivery

        val baseMixedSettlement = calculateMixedPaymentSettlement(
            productAmount = productAmt,
            deliveryFee = deliveryFee,
            partialTransferAmount = blocksSummary?.let { it.totalTransferBase + it.totalPosBase } ?: state.partialTransferAmount
        )

        val cashToCollectForChange = when (effectiveMethod) {
            PaymentMethodType.CASH -> totalAmount
            PaymentMethodType.MIXED -> baseMixedSettlement.cashToCollect
            else -> 0.0
        }

        val hasCashSpec = state.cashPaidAmount > 0.009 || state.cashPaidNioAmount > 0.009 || state.cashPaidUsdAmount > 0.009
        val changeDetails = if (!useBlocks && (effectiveMethod == PaymentMethodType.CASH || effectiveMethod == PaymentMethodType.MIXED) && hasCashSpec) {
            calculateCashChange(
                cashToCollectInBase = cashToCollectForChange,
                paidAmount = state.cashPaidAmount,
                paidCurrency = state.cashPaidCurrency,
                baseCurrencySymbol = state.config.currencySymbol,
                exchangeRate = state.config.usdExchangeRate,
                requestedChangeProvider = state.changeProvider,
                paidNioAmount = state.cashPaidNioAmount,
                paidUsdAmount = state.cashPaidUsdAmount
            )
        } else null

        val mixedSettlement = calculateMixedPaymentSettlement(
            productAmount = productAmt,
            deliveryFee = deliveryFee,
            partialTransferAmount = blocksSummary?.let { it.totalTransferBase + it.totalPosBase } ?: state.partialTransferAmount,
            storeChangeAdvance = blocksSummary?.totalStoreChangeAdvanceBase ?: changeDetails?.storeChangeAdvanceInBase ?: 0.0
        )

        val settlementNote = if (blocksSummary != null) {
            buildString {
                append("Bloques: ${blocksSummary.formatHumanSummary(state.config.currencySymbol)}. ")
                if (blocksSummary.storeCashOwedByDriver > 0.009) {
                    append("Entrega a tienda: ${RoutingAndFareCalculator.formatMoney(blocksSummary.storeCashOwedByDriver, state.config.currencySymbol)}. ")
                }
                if (blocksSummary.driverCashRetained > 0.009) {
                    append("Retiene envío: ${RoutingAndFareCalculator.formatMoney(blocksSummary.driverCashRetained, state.config.currencySymbol)}. ")
                }
                if (blocksSummary.driverPendingFromStore > 0.009) {
                    append("Tienda le debe: ${RoutingAndFareCalculator.formatMoney(blocksSummary.driverPendingFromStore, state.config.currencySymbol)}.")
                }
            }.trim()
        } else {
            RoutingAndFareCalculator.buildDriverSettlementNote(
                paymentMethod = state.selectedPaymentMethod,
                transferBank = state.selectedTransferBank,
                productAmount = productAmt,
                deliveryFee = deliveryFee,
                currencySymbol = state.config.currencySymbol,
                isPaymentPendingOnDelivery = state.isPaymentPendingOnDelivery,
                partialTransferAmount = state.partialTransferAmount,
                cashPaidAmount = state.cashPaidAmount,
                cashPaidCurrency = state.cashPaidCurrency,
                usdExchangeRate = state.config.usdExchangeRate,
                changeProvider = state.changeProvider,
                cashPaidNioAmount = state.cashPaidNioAmount,
                cashPaidUsdAmount = state.cashPaidUsdAmount
            )
        }

        val surchargesList = mutableListOf<String>()
        if (productAmt > 0) surchargesList.add("Mercadería: ${state.config.currencySymbol}${productAmt.toInt()}")
        if (blocksSummary != null) {
            surchargesList.add("Pagos: ${blocksSummary.formatHumanSummary(state.config.currencySymbol)}")
        } else {
            if (state.selectedPaymentMethod == PaymentMethodType.MIXED) {
                surchargesList.add("Abono Transf: ${state.config.currencySymbol}${mixedSettlement.transferAmount.toInt()} / Efectivo: ${state.config.currencySymbol}${mixedSettlement.cashToCollect.toInt()}")
            }
            if (changeDetails != null && changeDetails.isMixedCurrencyPayment) {
                surchargesList.add(
                    "Efectivo: ${RoutingAndFareCalculator.formatMoney(changeDetails.paidUsdAmount, "$")} + ${RoutingAndFareCalculator.formatMoney(changeDetails.paidNioAmount, "C$")}"
                )
            }
            if (changeDetails != null && changeDetails.hasChangeDue) {
                val tag = if (changeDetails.effectiveChangeProvider == ChangeProvider.STORE) "Tienda" else "Motorizado"
                surchargesList.add("Cambio: ${RoutingAndFareCalculator.formatMoney(changeDetails.changeDueInBase, state.config.currencySymbol)} ($tag)")
            }
        }
        if (quote.offHoursApplied) surchargesList.add("Recargo nocturno")
        if (quote.holidayApplied) surchargesList.add("Día festivo")
        if (quote.rainApplied) surchargesList.add("Lluvia/Demanda")
        if (quote.manualExtraAdjustment != 0.0) surchargesList.add("Recargo manual")
        if (quote.customTotalOverride != null) {
            val diff = quote.finalRoundedTotal - quote.customTotalOverride
            if (diff > 0.01) {
                surchargesList.add("Tarifa preferencial (-${state.config.currencySymbol}${diff.toInt()})")
            } else {
                surchargesList.add("Tarifa editada")
            }
        }
        state.selectedZone?.let { surchargesList.add("Zona: ${it.name}") }

        val now = Date()
        val dateIsoFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val timeFormat = SimpleDateFormat("hh:mm a", Locale.US)

        val isAutoPaidInCash = if (blocksSummary != null) {
            blocksSummary.isDriverFullyPaidByCash
        } else {
            when (state.selectedPaymentMethod) {
                PaymentMethodType.CASH -> true
                PaymentMethodType.MIXED -> mixedSettlement.isDriverFullyPaidByCash
                PaymentMethodType.TRANSFER, PaymentMethodType.POS -> false
            }
        }

        val autoPaidLabel = if (blocksSummary != null) {
            if (blocksSummary.isDriverFullyPaidByCash) "Auto-descontado en efectivo" else ""
        } else {
            when (state.selectedPaymentMethod) {
                PaymentMethodType.CASH -> "Auto-descontado en efectivo"
                PaymentMethodType.MIXED -> if (mixedSettlement.isDriverFullyPaidByCash) "Auto-descontado en efectivo (Pago Mixto)" else ""
                PaymentMethodType.TRANSFER, PaymentMethodType.POS -> ""
            }
        }

        val creatorId = state.activeSession?.userId ?: "local_admin"
        val creatorName = state.activeSession?.displayName ?: "Tienda"
        val nowMillis = System.currentTimeMillis()

        val record = SavedQuoteRecord(
            id = UUID.randomUUID().toString(),
            dateIso = dateIsoFormat.format(now),
            timestamp = timeFormat.format(now),
            customerNote = state.customerNote.ifBlank { "Cliente ColorShop" },
            customerPhone = state.customerPhone,
            orderComments = state.orderComments,
            approximateDeliveryTime = state.approximateDeliveryTime,
            receiptPhotoUri = state.receiptPhotoUri,
            courierId = courier?.id ?: "",
            courierName = courier?.name ?: "Walter",
            courierInitials = courier?.initials ?: "W",
            courierPhone = courier?.phone ?: "",
            paymentMethod = effectiveMethod,
            transferBank = effectiveBank.displayName,
            paymentDetail = if (blocksSummary != null) {
                blocksSummary.formatHumanSummary(state.config.currencySymbol)
            } else {
                when (state.selectedPaymentMethod) {
                    PaymentMethodType.CASH -> {
                        val base = "Cobro Efectivo: ${RoutingAndFareCalculator.formatMoney(totalAmount, state.config.currencySymbol)}"
                        val splitTag = if (changeDetails != null && changeDetails.isMixedCurrencyPayment) {
                            " (${RoutingAndFareCalculator.formatMoney(changeDetails.paidUsdAmount, "$")} + ${RoutingAndFareCalculator.formatMoney(changeDetails.paidNioAmount, "C$")})"
                        } else ""
                        if (changeDetails != null && changeDetails.hasChangeDue) {
                            val tag = if (changeDetails.effectiveChangeProvider == ChangeProvider.STORE) "Tienda" else "Motorizado"
                            "$base$splitTag · Cambio ${RoutingAndFareCalculator.formatMoney(changeDetails.changeDueInBase, state.config.currencySymbol)} ($tag)"
                        } else "$base$splitTag"
                    }
                    PaymentMethodType.TRANSFER -> "Transf. ${state.selectedTransferBank.displayName} (${state.config.currencySymbol} ${totalAmount.toInt()})"
                    PaymentMethodType.POS -> "POS Tarjeta (${state.config.currencySymbol} ${totalAmount.toInt()})"
                    PaymentMethodType.MIXED -> {
                        val base = "Transf. ${state.selectedTransferBank.displayName} ${state.config.currencySymbol}${mixedSettlement.transferAmount.toInt()} + Efectivo ${state.config.currencySymbol}${mixedSettlement.cashToCollect.toInt()}"
                        val splitTag = if (changeDetails != null && changeDetails.isMixedCurrencyPayment) {
                            " (${RoutingAndFareCalculator.formatMoney(changeDetails.paidUsdAmount, "$")} + ${RoutingAndFareCalculator.formatMoney(changeDetails.paidNioAmount, "C$")})"
                        } else ""
                        if (changeDetails != null && changeDetails.hasChangeDue) {
                            val tag = if (changeDetails.effectiveChangeProvider == ChangeProvider.STORE) "Tienda" else "Motorizado"
                            "$base$splitTag · Cambio ${RoutingAndFareCalculator.formatMoney(changeDetails.changeDueInBase, state.config.currencySymbol)} ($tag)"
                        } else "$base$splitTag"
                    }
                }
            },
            receiptId = "#${state.currentReceiptCode}",
            destinationLat = dest.coordinate.latitude,
            destinationLng = dest.coordinate.longitude,
            destinationLabel = dest.label,
            capturedAtTime = dest.capturedAtTime,
            distanceKm = quote.effectiveDistanceKm,
            durationMinutes = (quote.durationMinutes?.roundToInt() ?: 14).coerceAtLeast(1),
            modeLabel = quote.usedMode.shortLabel,
            surchargesSummary = if (surchargesList.isEmpty()) "Entrega estándar a domicilio" else surchargesList.joinToString(" · "),
            productAmount = productAmt,
            deliveryFee = deliveryFee,
            totalAmount = totalAmount,
            currencySymbol = state.config.currencySymbol,
            orderStatus = OrderStatus.EN_RUTA,
            driverSettlementNote = settlementNote,
            isDriverPaid = isAutoPaidInCash,
            driverPaidAt = autoPaidLabel,
            isPaymentPendingOnDelivery = effectivePendingOnDelivery,
            partialTransferAmount = if (blocksSummary != null) {
                blocksSummary.totalTransferBase + blocksSummary.totalPosBase
            } else if (state.selectedPaymentMethod == PaymentMethodType.MIXED) {
                mixedSettlement.transferAmount
            } else 0.0,
            partialCashAmount = blocksSummary?.totalCashToCollectBase
                ?: if (state.selectedPaymentMethod == PaymentMethodType.MIXED) mixedSettlement.cashToCollect else 0.0,
            cashPaidAmount = changeDetails?.paidAmount ?: 0.0,
            cashPaidCurrency = blocksSummary?.derivedCashCurrency ?: state.cashPaidCurrency,
            exchangeRateUsed = state.config.usdExchangeRate,
            changeProvider = changeDetails?.effectiveChangeProvider ?: ChangeProvider.NONE,
            changeAmount = blocksSummary?.totalChangeDueBase ?: changeDetails?.changeDueInBase ?: 0.0,
            storeChangeAdvance = blocksSummary?.totalStoreChangeAdvanceBase ?: changeDetails?.storeChangeAdvanceInBase ?: 0.0,
            cashPaidNioAmount = blocksSummary?.totalCashNioHeld ?: changeDetails?.paidNioAmount ?: 0.0,
            cashPaidUsdAmount = blocksSummary?.totalCashUsdHeld ?: changeDetails?.paidUsdAmount ?: 0.0,
            paymentLines = if (useBlocks) state.paymentLines else emptyList(),
            createdByUserId = creatorId,
            createdByName = creatorName,
            updatedByName = creatorName,
            updatedAtMillis = nowMillis
        )

        val updatedHistory = listOf(record) + state.history
        repository.saveHistory(updatedHistory)
        _uiState.update {
            it.copy(
                history = updatedHistory,
                statusBannerMessage = null,
                isCurrentQuoteSaved = true
            )
        }
        viewModelScope.launch { cloudSync.upsertOrder(record) }
        return true
    }

    fun updateOrderStatus(recordId: String, newStatus: OrderStatus) {
        val timeFormat = SimpleDateFormat("hh:mm a", Locale.US)
        val deliveredTime = if (newStatus == OrderStatus.ENTREGADO) timeFormat.format(Date()) else ""
        val actor = _uiState.value.activeSession?.displayName ?: "Tienda"
        val nowMillis = System.currentTimeMillis()
        val updated = _uiState.value.history.map {
            if (it.id == recordId) {
                it.copy(
                    orderStatus = newStatus,
                    deliveredAt = if (newStatus == OrderStatus.ENTREGADO) deliveredTime else "",
                    updatedByName = actor,
                    updatedAtMillis = nowMillis
                )
            } else it
        }
        repository.saveHistory(updated)
        _uiState.update { it.copy(history = updated) }
        viewModelScope.launch {
            cloudSync.updateOrderStatus(recordId, newStatus, actor, deliveredTime)
        }
    }

    fun toggleDriverPaymentStatus(recordId: String) {
        val timeFormat = SimpleDateFormat("yyyy-MM-dd hh:mm a", Locale.US)
        val nowIso = timeFormat.format(Date())
        val actor = _uiState.value.activeSession?.displayName ?: "Tienda"
        val nowMillis = System.currentTimeMillis()
        var targetPaid = false
        var targetPaidAt = ""
        val updated = _uiState.value.history.map { record ->
            if (record.id == recordId) {
                val nowPaid = !record.isDriverPaid
                targetPaid = nowPaid
                targetPaidAt = if (nowPaid) nowIso else ""
                record.copy(
                    isDriverPaid = nowPaid,
                    driverPaidAt = targetPaidAt,
                    updatedByName = actor,
                    updatedAtMillis = nowMillis
                )
            } else {
                record
            }
        }
        repository.saveHistory(updated)
        _uiState.update { it.copy(history = updated) }
        viewModelScope.launch {
            cloudSync.toggleDriverPaid(recordId, targetPaid, targetPaidAt, actor)
        }
    }

    fun addStoreCommentToOrder(recordId: String, message: String) {
        val clean = message.trim()
        if (clean.isBlank()) return
        val session = _uiState.value.activeSession
        val authorName = session?.displayName ?: "Tienda"
        val authorRole = session?.role?.label ?: "Tienda"
        val timeFormat = SimpleDateFormat("hh:mm a", Locale.US)
        val comment = OrderComment(
            id = UUID.randomUUID().toString(),
            authorName = authorName,
            authorRole = authorRole,
            message = clean,
            timestamp = timeFormat.format(Date()),
            createdAtMillis = System.currentTimeMillis()
        )
        val updated = _uiState.value.history.map { rec ->
            if (rec.id == recordId) {
                rec.copy(
                    driverComments = rec.driverComments + comment,
                    updatedByName = authorName,
                    updatedAtMillis = comment.createdAtMillis
                )
            } else rec
        }
        repository.saveHistory(updated)
        _uiState.update { it.copy(history = updated) }
        viewModelScope.launch {
            cloudSync.addOrderComment(recordId, comment, authorName)
        }
    }

    fun loadRecordFromHistory(record: SavedQuoteRecord) {
        val restoredDest = FrozenDestination(
            coordinate = GeoCoordinate(record.destinationLat, record.destinationLng),
            label = record.destinationLabel,
            sourceRawText = "${record.destinationLat}, ${record.destinationLng}",
            capturedAtTime = record.capturedAtTime.ifBlank { record.timestamp },
            isFrozen = true,
            sourceType = LocationSourceType.WHATSAPP_SHARE
        )
        _uiState.update { state ->
            val restoredCourier = state.couriers.find {
                (record.courierId.isNotBlank() && it.id == record.courierId) ||
                    it.name.equals(record.courierName, ignoreCase = true)
            } ?: state.selectedCourier
            val restoredBank = TransferBankType.entries.find { it.displayName.equals(record.transferBank, ignoreCase = true) } ?: TransferBankType.BAC
            state.copy(
                customerNote = record.customerNote,
                customerPhone = record.customerPhone,
                orderComments = record.orderComments,
                approximateDeliveryTime = record.approximateDeliveryTime,
                receiptPhotoUri = record.receiptPhotoUri,
                productAmount = record.productAmount,
                productAmountInput = if (record.productAmount > 0) String.format(Locale.US, "%.0f", record.productAmount) else "",
                partialTransferAmount = record.effectiveTransferAmount,
                partialTransferAmountInput = if (record.paymentMethod == PaymentMethodType.MIXED && record.effectiveTransferAmount > 0) formatCleanAmount(record.effectiveTransferAmount) else "",
                partialCashAmountInput = if (record.paymentMethod == PaymentMethodType.MIXED && record.effectiveCashToCollect > 0) formatCleanAmount(record.effectiveCashToCollect) else "",
                cashPaidAmount = record.cashPaidAmount,
                cashPaidAmountInput = if (record.cashPaidAmount > 0.0) formatCleanAmount(record.cashPaidAmount) else "",
                cashPaidCurrency = record.cashPaidCurrency,
                changeProvider = if (record.changeProvider == ChangeProvider.NONE) ChangeProvider.STORE else record.changeProvider,
                cashPaidNioAmount = record.cashPaidNioAmount,
                cashPaidNioInput = if (record.cashPaidNioAmount > 0.0) formatCleanAmount(record.cashPaidNioAmount) else "",
                cashPaidUsdAmount = record.cashPaidUsdAmount,
                cashPaidUsdInput = if (record.cashPaidUsdAmount > 0.0) formatCleanAmount(record.cashPaidUsdAmount) else "",
                selectedPaymentMethod = record.paymentMethod,
                selectedTransferBank = restoredBank,
                selectedCourier = restoredCourier,
                isPaymentPendingOnDelivery = record.isPaymentPendingOnDelivery,
                inputLinkOrText = restoredDest.coordinate.toStaticGoogleMapsUrl(),
                isCurrentQuoteSaved = true,
                usePaymentBlocks = record.paymentLines.isNotEmpty(),
                paymentLines = record.paymentLines
            )
        }
        viewModelScope.launch {
            computeRouteAndQuoteForDestination(
                destination = restoredDest,
                bannerMsg = null
            )
        }
    }

    fun deleteHistoryRecord(id: String) {
        val updated = _uiState.value.history.filterNot { it.id == id }
        repository.saveHistory(updated)
        _uiState.update { it.copy(history = updated) }
        viewModelScope.launch { cloudSync.deleteOrder(id) }
    }

    fun clearAllHistory() {
        repository.saveHistory(emptyList())
        _uiState.update { it.copy(history = emptyList()) }
    }

    private suspend fun computeRouteAndQuoteForDestination(
        destination: FrozenDestination,
        bannerMsg: String?
    ) {
        val stateSnapshot = _uiState.value
        val cfg = stateSnapshot.config
        val route = RoutingAndFareCalculator.calculateRoute(
            origin = cfg.storeCoordinate,
            destination = destination.coordinate,
            preferredMode = stateSnapshot.selectedCalculationMode,
            straightLineFactor = cfg.straightLineFactor
        )

        // Detección de zonas aledañas (sugerencia no agresiva con confirmación del usuario)
        val autoDetectedZone = ZoneDetector.detectZone(
            coord = destination.coordinate,
            addressText = destination.label,
            availableZones = stateSnapshot.zones,
            townOrMunicipality = destination.detectedZoneMunicipality
        )

        // Si el usuario ya había confirmado la misma zona para esta ubicación (ej. al terminar geocodificación inversa),
        // mantenerla seleccionada; de lo contrario, dejar tarifa estándar y mostrar sugerencia para confirmar.
        val keepConfirmedZone = stateSnapshot.selectedZone != null &&
            autoDetectedZone != null &&
            stateSnapshot.selectedZone.id == autoDetectedZone.id

        val activeZone = if (keepConfirmedZone) {
            autoDetectedZone
        } else if (!stateSnapshot.isZoneAutoDetected && stateSnapshot.selectedZone != null && autoDetectedZone == null) {
            stateSnapshot.selectedZone
        } else {
            null
        }

        val shouldPromptZone = autoDetectedZone != null && activeZone == null

        val quote = RoutingAndFareCalculator.calculateQuoteBreakdown(
            route = route,
            modeOverride = stateSnapshot.selectedCalculationMode,
            config = cfg,
            applyOffHours = stateSnapshot.applyOffHours,
            applyHoliday = stateSnapshot.applyHoliday,
            applyRainOrDemand = stateSnapshot.applyRainOrDemand,
            manualExtraAdjustment = stateSnapshot.manualAdjustment,
            activeZone = activeZone,
            destinationCoord = destination.coordinate
        ).copy(
            selectedZoneName = activeZone?.name,
            customTotalOverride = null
        )

        val shouldPrompt = !shouldPromptZone &&
            cfg.preferentialAutoPrompt &&
            quote.finalRoundedTotal > cfg.preferentialThreshold &&
            stateSnapshot.customTotalOverride == null

        val suggestedRate = if (quote.finalRoundedTotal > cfg.preferentialThreshold) {
            RoutingAndFareCalculator.calculatePreferentialFare(
                calculatedTotal = quote.finalRoundedTotal,
                threshold = cfg.preferentialThreshold,
                discountPercent = cfg.preferentialDiscountPercent,
                roundingMode = cfg.roundingMode
            )
        } else {
            0.0
        }

        _uiState.update {
            it.copy(
                frozenDestination = destination,
                selectedZone = activeZone,
                suggestedZone = autoDetectedZone,
                showZoneConfirmDialog = shouldPromptZone,
                isZoneAutoDetected = activeZone != null && autoDetectedZone != null,
                routeResult = route,
                quoteBreakdown = quote,
                customTotalOverride = null,
                isPreferentialApplied = false,
                isCurrentQuoteSaved = false,
                showPreferentialRateDialog = shouldPrompt,
                suggestedPreferentialRate = suggestedRate,
                isLoadingRouteOrLink = false,
                statusBannerMessage = bannerMsg,
                errorMessage = null
            )
        }
    }

    private fun DeliveryUiState.recalculateQuote(): DeliveryUiState {
        val currentRoute = routeResult ?: return this

        val updatedQuote = RoutingAndFareCalculator.calculateQuoteBreakdown(
            route = currentRoute,
            modeOverride = selectedCalculationMode,
            config = config,
            applyOffHours = applyOffHours,
            applyHoliday = applyHoliday,
            applyRainOrDemand = applyRainOrDemand,
            manualExtraAdjustment = manualAdjustment,
            activeZone = selectedZone,
            destinationCoord = frozenDestination?.coordinate
        ).copy(
            selectedZoneName = selectedZone?.name,
            customTotalOverride = customTotalOverride
        )

        val suggestedRate = if (updatedQuote.finalRoundedTotal > config.preferentialThreshold) {
            RoutingAndFareCalculator.calculatePreferentialFare(
                calculatedTotal = updatedQuote.finalRoundedTotal,
                threshold = config.preferentialThreshold,
                discountPercent = config.preferentialDiscountPercent,
                roundingMode = config.roundingMode
            )
        } else {
            0.0
        }

        val stillPreferential = customTotalOverride != null &&
            customTotalOverride < updatedQuote.finalRoundedTotal &&
            isPreferentialApplied

        return copy(
            quoteBreakdown = updatedQuote,
            suggestedPreferentialRate = suggestedRate,
            isPreferentialApplied = stillPreferential
        )
    }
}
