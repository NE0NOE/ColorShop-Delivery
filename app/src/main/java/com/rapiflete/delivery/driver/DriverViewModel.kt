package com.rapiflete.delivery.driver

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.firestore.ListenerRegistration
import com.rapiflete.delivery.data.CloudSyncRepository
import com.rapiflete.delivery.data.PreferencesRepository
import com.rapiflete.delivery.model.ActiveSession
import com.rapiflete.delivery.model.OrderComment
import com.rapiflete.delivery.model.OrderStatus
import com.rapiflete.delivery.model.SavedQuoteRecord
import com.rapiflete.delivery.model.UserRole
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID

data class DriverUiState(
    val session: ActiveSession? = null,
    val orders: List<SavedQuoteRecord> = emptyList(),
    val selectedDateIso: String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()),
    val selectedTab: Int = 0, // 0 = Mis Pedidos, 1 = Mi Cuadre
    val orderFilter: String = "EN_PROCESO", // EN_PROCESO, ENTREGADOS, TODOS
    val isCloudConnected: Boolean = false,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val statusBanner: String? = null,
    val exchangeRate: Double = 36.60,
    val currencySymbol: String = "C$"
)

class DriverViewModel(application: Application) : AndroidViewModel(application) {

    private val localRepo = PreferencesRepository(application.applicationContext)
    private val cloudSync = CloudSyncRepository(application.applicationContext, localRepo)

    private var ordersListener: ListenerRegistration? = null
    private var configListener: ListenerRegistration? = null
    private var tokenListener: ListenerRegistration? = null

    private val _uiState = MutableStateFlow(DriverUiState())
    val uiState: StateFlow<DriverUiState> = _uiState.asStateFlow()

    init {
        val cfg = localRepo.loadConfig()
        val savedSession = localRepo.loadActiveSession()?.takeIf { it.role == UserRole.COURIER }
        _uiState.update {
            it.copy(
                session = savedSession,
                isCloudConnected = cloudSync.isCloudAvailable,
                exchangeRate = cfg.usdExchangeRate,
                currencySymbol = cfg.currencySymbol
            )
        }

        if (savedSession != null) {
            if (cloudSync.isCloudAvailable) {
                viewModelScope.launch {
                    val ok = cloudSync.refreshSessionIfCloud(savedSession)
                    if (ok) {
                        startCloudListeners(savedSession)
                    } else {
                        logout()
                        _uiState.update {
                            it.copy(errorMessage = "Tu código fue revocado o expiró. Solicita un nuevo código a ColorShop.")
                        }
                    }
                }
            } else {
                loadLocalCourierOrders(savedSession)
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        stopListeners()
    }

    private fun stopListeners() {
        ordersListener?.remove()
        configListener?.remove()
        tokenListener?.remove()
        ordersListener = null
        configListener = null
        tokenListener = null
    }

    private fun loadLocalCourierOrders(session: ActiveSession) {
        val all = localRepo.loadHistory()
        val filtered = all.filter {
            (session.courierId.isNotBlank() && it.courierId == session.courierId) ||
                it.courierName.equals(session.displayName, ignoreCase = true)
        }
        _uiState.update { it.copy(orders = filtered) }
    }

    private fun startCloudListeners(session: ActiveSession) {
        stopListeners()
        if (!cloudSync.isCloudAvailable) {
            loadLocalCourierOrders(session)
            return
        }

        ordersListener = cloudSync.observeCourierOrders(session.courierId) { cloudOrders ->
            _uiState.update { it.copy(orders = cloudOrders) }
        }
        configListener = cloudSync.observeStoreConfig { cfg, _, _ ->
            localRepo.saveConfig(cfg)
            _uiState.update {
                it.copy(
                    exchangeRate = cfg.usdExchangeRate,
                    currencySymbol = cfg.currencySymbol
                )
            }
        }
        tokenListener = cloudSync.observeTokenValidity(session.accessToken) {
            logout()
            _uiState.update {
                it.copy(errorMessage = "Tu acceso fue revocado por ColorShop.")
            }
        }
    }

    fun loginWithToken(code: String) {
        if (_uiState.value.isLoading) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            val result = cloudSync.loginWithToken(code, isDriverApp = true)
            result.fold(
                onSuccess = { session ->
                    _uiState.update {
                        it.copy(
                            session = session,
                            isLoading = false,
                            errorMessage = null,
                            isCloudConnected = cloudSync.isCloudAvailable
                        )
                    }
                    if (cloudSync.isCloudAvailable) {
                        startCloudListeners(session)
                    } else {
                        loadLocalCourierOrders(session)
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = err.message ?: "Código inválido"
                        )
                    }
                }
            )
        }
    }

    fun logout() {
        stopListeners()
        localRepo.saveActiveSession(null)
        _uiState.update {
            it.copy(
                session = null,
                orders = emptyList(),
                errorMessage = null,
                statusBanner = null
            )
        }
    }

    fun selectTab(tab: Int) {
        _uiState.update { it.copy(selectedTab = tab) }
    }

    fun selectFilter(filter: String) {
        _uiState.update { it.copy(orderFilter = filter) }
    }

    fun shiftDate(daysDelta: Int) {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val cal = Calendar.getInstance()
        runCatching {
            cal.time = sdf.parse(_uiState.value.selectedDateIso) ?: Date()
        }
        cal.add(Calendar.DAY_OF_YEAR, daysDelta)
        _uiState.update { it.copy(selectedDateIso = sdf.format(cal.time)) }
    }

    fun resetToToday() {
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        _uiState.update { it.copy(selectedDateIso = today) }
    }

    fun markOrderDelivered(orderId: String) {
        val actor = _uiState.value.session?.displayName ?: "Motorizado"
        val deliveredTime = SimpleDateFormat("hh:mm a", Locale.US).format(Date())
        val nowMillis = System.currentTimeMillis()
        updateLocalAndStateOrder(orderId) { rec ->
            rec.copy(
                orderStatus = OrderStatus.ENTREGADO,
                deliveredAt = deliveredTime,
                updatedByName = actor,
                updatedAtMillis = nowMillis
            )
        }
        viewModelScope.launch {
            cloudSync.updateOrderStatus(orderId, OrderStatus.ENTREGADO, actor, deliveredTime)
        }
    }

    fun markOrderInRoute(orderId: String) {
        val actor = _uiState.value.session?.displayName ?: "Motorizado"
        val nowMillis = System.currentTimeMillis()
        updateLocalAndStateOrder(orderId) { rec ->
            rec.copy(
                orderStatus = OrderStatus.EN_RUTA,
                deliveredAt = "",
                updatedByName = actor,
                updatedAtMillis = nowMillis
            )
        }
        viewModelScope.launch {
            cloudSync.updateOrderStatus(orderId, OrderStatus.EN_RUTA, actor, "")
        }
    }

    fun sendComment(orderId: String, text: String) {
        val clean = text.trim()
        if (clean.isBlank()) return
        val session = _uiState.value.session ?: return
        val timeStr = SimpleDateFormat("hh:mm a", Locale.US).format(Date())
        val comment = OrderComment(
            id = UUID.randomUUID().toString(),
            authorName = session.displayName,
            authorRole = "Motorizado",
            message = clean,
            timestamp = timeStr,
            createdAtMillis = System.currentTimeMillis()
        )
        updateLocalAndStateOrder(orderId) { rec ->
            rec.copy(
                driverComments = rec.driverComments + comment,
                updatedByName = session.displayName,
                updatedAtMillis = comment.createdAtMillis
            )
        }
        viewModelScope.launch {
            cloudSync.addOrderComment(orderId, comment, session.displayName)
        }
    }

    private fun updateLocalAndStateOrder(orderId: String, transform: (SavedQuoteRecord) -> SavedQuoteRecord) {
        val nextDriverOrders = _uiState.value.orders.map { if (it.id == orderId) transform(it) else it }
        _uiState.update { it.copy(orders = nextDriverOrders) }

        if (!cloudSync.isCloudAvailable) {
            val allLocal = localRepo.loadHistory().map { if (it.id == orderId) transform(it) else it }
            localRepo.saveHistory(allLocal)
        }
    }
}
