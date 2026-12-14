# 03. Documentación Técnica y Arquitectura del Sistema — ColorShop Delivery

**Versión base documentada:** `v1.10.0` (`versionCode = 14`)  
**Arquitectura objetivo documentada:** `v2.0` (Pagos por Bloques + Nube Tiempo Real + Sub-App Motorizados)

---

## 1. Ficha Técnica del Proyecto (Estado Actual `v1.10.0`)

| Característica | Valor Actual Verificado |
| :--- | :--- |
| **Nombre del paquete (`applicationId`)** | `com.rapiflete.delivery` |
| **Versión / Código de versión** | `1.10.0` / `versionCode = 14` |
| **Plataforma objetivo** | Android Nativo (`minSdk = 24` / Android 7.0, `compileSdk = 34`, `targetSdk = 34`) |
| **Lenguaje y UI** | Kotlin + Jetpack Compose (`compose-bom:2024.09.00`, Material 3) |
| **Compilación JVM** | Java 17 (`JavaVersion.VERSION_17`) |
| **Motor de mapas** | `org.osmdroid:osmdroid-android:6.1.20` (OpenStreetMap, sin API key) |
| **Asincronía** | `org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1` |
| **Pruebas unitarias** | `junit:junit:4.13.2` (`DeliveryCalculatorAndParserTest.kt`) |
| **Persistencia actual** | Local por dispositivo vía `SharedPreferences` (`colorshop_delivery_prefs`) |
| **Servicios externos actuales** | OSRM (`router.project-osrm.org` y `routing.openstreetmap.de`), Nominatim (OpenStreetMap), Intents hacia Google Maps / Waze / WhatsApp |

---

## 2. Arquitectura Actual (`v1.10.0`)

El sistema sigue el patrón **MVVM (Model-View-ViewModel)** con estado reactivo centralizado en `StateFlow<DeliveryUiState>` dentro de `DeliveryViewModel`.

```mermaid
flowchart TD
    UI["Pantallas Compose<br/>CalculatorScreen · HistoryScreen · SettingsScreen · CouriersScreen"] --> VM["DeliveryViewModel<br/>Estado: DeliveryUiState"]
    MA["MainActivity<br/>Intents SEND / VIEW (WhatsApp, Maps, Waze)"] --> VM
    VM --> REPO["PreferencesRepository<br/>SharedPreferences: colorshop_delivery_prefs"]
    VM --> LOC["LocationParserAndFreezer<br/>Enlaces cortos, Plus Codes, Nominatim"]
    VM --> ROUTE["RoutingAndFareCalculator<br/>OSRM, Haversine, tarifas y recargos"]
    VM --> ZONE["ZoneDetector<br/>Detección por radio y texto"]
    UI --> REC["ReceiptImageGenerator<br/>Bitmaps PNG y FileProvider"]
```

### Inventario de Módulos Fuente

| Capa | Archivo | Responsabilidad principal |
| :--- | :--- | :--- |
| **Entrada / Navegación** | `MainActivity.kt` | Splash screen, `HorizontalPager` (Cotizar, Historial, Configuración), acceso a Repartidores e interceptación de `Intent.ACTION_SEND` y `Intent.ACTION_VIEW` (`geo:`, `google.navigation:`, enlaces de Google Maps y Waze). |
| **Modelos de Dominio** | `model/DeliveryModels.kt` | Estructuras de datos (`StoreAndPricingConfig`, `CourierDriver`, `SpecialZoneRule`, `CatalogProductPreset`, `FrozenDestination`, `QuoteBreakdown`, `SavedQuoteRecord`) y cálculos puros (`calculateCashChange`, `calculateMixedPaymentSettlement`, `calculateCourierCashCurrencySummary`). |
| **Estado y Lógica** | `viewmodel/DeliveryViewModel.kt` | Orquestación de cotizaciones, productos, métodos de pago, asignación de repartidores, zonas especiales, tarifa preferencial e historial. |
| **Persistencia** | `data/PreferencesRepository.kt` | Serialización JSON en `SharedPreferences` para configuración, repartidores, zonas, catálogo de productos e historial (máximo 300 registros guardados en `saveHistory`). |
| **Ubicación y Geocodificación** | `util/LocationParserAndFreezer.kt` | Extracción de teléfonos, decodificación de Plus Codes, resolución de enlaces cortos (`maps.app.goo.gl`, `goo.gl`), consulta y geocodificación inversa con Nominatim acotada al departamento de Managua. |
| **Rutas y Tarifas** | `util/RoutingAndFareCalculator.kt` | Cálculo Haversine, consulta de ruta real por calles en OSRM con respaldo de línea recta ajustada, redondeo (`NONE`, `MULTIPLE_5`, `MULTIPLE_10`) y recargos. |
| **Zonas Especiales** | `util/ZoneDetector.kt` | Detección automática por radio geográfico y palabras clave para municipios aledaños fuera de los 7 distritos urbanos de Managua. |
| **Comprobantes** | `util/ReceiptImageGenerator.kt` | Renderizado de recibos PNG para cliente, hoja de despacho para motorizado y reporte de liquidación; exportación mediante `FileProvider` (`com.rapiflete.delivery.fileprovider`). |
| **Interfaz (UI)** | `ui/screens/*.kt` y `ui/components/*.kt` | `CalculatorScreen.kt`, `HistoryScreen.kt`, `CouriersScreen.kt`, `SettingsScreen.kt`, `DeliveryOsmMapView.kt`, `ColorShopBranding.kt`. |

---

## 3. Reglas de Negocio y Motor Financiero Actual (`DeliveryModels.kt`)

### 3.1. Tarifación y Zonas
* **Tarifa urbana por defecto (Managua):** Mínimo **C\$ 40.00** (incluye **2.0 km**) + **C\$ 10.00** por cada km adicional, con redondeo por defecto a múltiplos de 5 (`RoundingMode.MULTIPLE_5`).
* **Modos de distancia:** `OSRM_DRIVING` (ruta real por calles) y `STRAIGHT_LINE_ADJUSTED` (Haversine × factor `1.30`).
* **Zonas especiales por defecto:**
  * *Ciudad Sandino*: base **C\$ 100.00** (radio `2.5 km`).
  * *Ticuantepe*: base **C\$ 120.00** (radio `2.5 km`).
  * *Tipitapa*: base **C\$ 120.00** (radio `3.0 km`).
* **Tarifa Preferencial:** Si el envío supera el umbral configurado (`preferentialThreshold = 150.0`), la app sugiere aplicar un descuento (`preferentialDiscountPercent = 15.0`).
* **Recargos configurables:** Fuera de horario (detección automática según horario semanal), feriado (`20.0`), lluvia / alta demanda (`20.0`) y ajuste manual.

### 3.2. Liquidación Tienda ↔ Motorizado (Fórmulas Verificadas)
Para cada pedido (`SavedQuoteRecord`):
* **Total del pedido (`totalAmount`):** `productAmount + deliveryFee`.
* **Efectivo retenido por el motorizado (`driverCashRetained`):** En `CASH` o `MIXED`, `min(effectiveCashToCollect + effectiveStoreChangeAdvance, deliveryFee)`.
* **Pendiente que la tienda debe al motorizado (`driverPendingFromStore`):**
  * `CASH`: `0.0` (se cobra de lo recaudado).
  * `TRANSFER` o `POS`: `deliveryFee`.
  * `MIXED`: `(deliveryFee - driverCashRetained).coerceAtLeast(0.0)`.
* **Efectivo que el motorizado debe entregar a la tienda (`storeCashOwedByDriver`):**
  * `CASH`: `productAmount + effectiveStoreChangeAdvance`.
  * `TRANSFER` o `POS`: `0.0`.
  * `MIXED`: `((effectiveCashToCollect + effectiveStoreChangeAdvance) - driverCashRetained).coerceAtLeast(0.0)`.
* **Control bimoneda en mano (`calculateCourierCashCurrencySummary`):** Suma neta de `driverNetNioHeld` y `driverNetUsdHeld` descontando cambio propio del motorizado (`ChangeProvider.DRIVER`), usando `exchangeRateUsed` (defecto `36.60`).

---

## 4. Arquitectura Objetivo `v2.0` (Nube Multi-Celular + Sub-App Motorizados)

La evolución `v2.0` conserva el núcleo matemático existente y resuelve tres necesidades operativas:
1. **Combinaciones flexibles de pago** (eliminando permutaciones rígidas).
2. **Sincronización en tiempo real entre 2–3 celulares de tienda** con trazabilidad de usuario creador.
3. **Sub-App Android `ColorShop Motorizado`** para entrega en calle, comentarios, fotos y cuadre diario.

### 4.1. Comparativa Técnica de Backend: Firebase Firestore vs. Supabase

| Criterio Técnico | Firebase (Firestore + Auth) | Supabase (PostgreSQL + Auth + Storage) |
| :--- | :--- | :--- |
| **Modo offline automático en Android** | **Nativo y transparente.** El SDK guarda escrituras locales en caché y sincroniza al volver la señal (ideal para motorizados en calle). | **Manual.** Requiere implementar cola local propia (ej. Room + WorkManager) para tolerar zonas sin cobertura. |
| **Pausa por inactividad (Capa Gratuita)** | **Nunca se pausa.** El plan Spark gratuito sigue activo indefinidamente. | **Se pausa a los 7 días sin actividad.** Si la tienda cierra una semana en feriados, hay que reactivarlo manualmente en consola. |
| **Cuota gratuita de base de datos** | 50,000 lecturas / 20,000 escrituras / 1 GB almacenamiento diario (sobra ampliamente para 30–150 pedidos/día). | 500 MB en PostgreSQL, usuarios activos y ancho de banda gratuitos suficientes para operación pequeña. |
| **Almacenamiento de fotos (Capa Gratuita)** | **Restricción clave:** En cuentas recientes, Firebase Storage exige activar plan **Blaze** (tarjeta vinculada), aunque el consumo de bajo volumen sigue costando **US\$ 0.00/mes**. | **Incluye 1 GB de Storage gratis sin tarjeta.** Con fotos comprimidas a ~100 KB caben ~8,000–10,000 entregas. |
| **Consultas y reportes financieros** | Modelo NoSQL por colecciones/documentos (bueno para tiempo real por fecha y por motorizado; agregaciones complejas se calculan en cliente o funciones). | SQL completo (ideal para reportes históricos complejos y filtros arbitrarios). |

#### Recomendación de Arquitectura para Prueba y Producción
* **Opción Principal Recomendada — Firebase Firestore + Auth:** Es la opción más robusta para el día a día en Nicaragua porque **no se pausa jamás** y su **caché offline nativa** evita que un motorizado pierda un estado *"Entregado"* en un barrio con mala señal.
  * *Para las fotos en capa gratuita sin costo:* Se puede usar **Firebase Blaze con alerta de presupuesto de US\$ 1** (manteniendo gasto real en US\$ 0 con fotos comprimidas y borrado a los 30–60 días), **o bien** usar **Firestore para datos en tiempo real + Supabase Storage / Cloudinary únicamente para subir las fotos** si no se desea vincular tarjeta aún.
* **Opción Alternativa — Supabase Todo-en-Uno:** Recomendable si se desea **cero tarjetas vinculadas desde el inicio** y consultas SQL, asumiendo el compromiso de abrir la app al menos cada pocos días (o mantener un ping semanal) para evitar la pausa automática del plan gratuito y programar reintentos offline en Android.

### 4.2. Separación en Dos APKs con Build Flavors (`tienda` y `motorizado`)

Dado que el 100% de la tienda y motorizados usan Android, se mantiene un único repositorio Gradle con dos `productFlavors` compartiendo `model/`, `util/` y la capa de datos en la nube:

```text
app/src/
├── main/        # Modelos, motor de pagos por bloques, parser, mapas, capa nube común
├── tienda/      # ColorShop Delivery (Cotizador, 2-3 operadores, tablero en vivo, tokens, liquidación)
└── motorizado/  # ColorShop Motorizado (Login token, mis pedidos, mapa, comentarios, foto, mi cuadre)
```

### 4.3. Nuevo Motor de "Pagos por Bloques" (`PaymentLine`)

En lugar de enumerar combinaciones rígidas (`CASH`, `TRANSFER`, `POS`, `MIXED` + `NIO`, `USD`, `MIXED_NIO_USD`), cada pedido almacena una lista ordenada de partidas:

```kotlin
data class PaymentLine(
    val id: String,
    val method: PaymentMethodType,       // CASH, TRANSFER, POS
    val currency: CashPaymentCurrency,   // NIO, USD
    val amountAppliedInLineCurrency: Double,
    val exchangeRateUsed: Double,
    val bank: TransferBankType? = null,
    val cashTendered: Double? = null,    // Billete con que paga (solo si CASH)
    val changeProvider: ChangeProvider = ChangeProvider.NONE
)
```

* **Experiencia rápida (1 toque):** Si el operador selecciona `Efectivo C$`, `Efectivo US$`, `Transferencia` o `POS`, se genera automáticamente 1 bloque por el 100% del total.
* **Experiencia combinada:** El botón **`+ Agregar otro pago`** añade un segundo o tercer bloque mostrando el saldo restante convertido dinámicamente entre `C$` y `US$`.
* **Liquidación unificada:**
  * Suma de bloques `CASH` → efectivo que recolecta el motorizado (desglosado en `NIO` y `USD`).
  * Suma de bloques `TRANSFER` y `POS` → fondos directos a tienda.
  * `driverCashRetained = min(totalCashCollectedBase + storeChangeAdvance, deliveryFee)`.
  * `driverPendingFromStore = max(0, deliveryFee - driverCashRetained)`.
  * `storeCashOwedByDriver = max(0, (totalCashCollectedBase + storeChangeAdvance) - driverCashRetained)`.

### 4.4. Autenticación por Token Revocable y Trazabilidad

* **Colección `access_tokens`:** Cada operador de tienda (*Ana*, *María*, *Admin*) y cada repartidor (*Walter*, etc.) recibe un código único (ej. 6 dígitos o `CS-5328`) almacenado como hash/referencia en la nube con:
  * `role`: `ADMIN` | `DISPATCHER` | `COURIER`
  * `displayName`: nombre visible en trazabilidad (ej. `"Ana"`)
  * `courierId`: vinculado al repartidor si `role == COURIER`
  * `active`: booleano (`true` / `false`) para revocación instantánea.
* **Trazabilidad en Pedidos:** Cada pedido guarda `createdByUserId`, `createdByName`, `createdAt`, `updatedByName`, `updatedAt`, permitiendo ver en los 2–3 celulares de tienda: *"Creado por Ana · 10:15 AM · Asignado a Walter"*.
* **Seguridad de Acceso:** La Sub-App Motorizado consulta únicamente los pedidos donde `courierId == token.courierId` y solo tiene permiso para actualizar estado, agregar comentario en `order_comments` y adjuntar URL de foto de entrega.

### 4.5. Estrategia de Fotos Comprimidas (Cero Saturación de Nube)

1. Al capturar o seleccionar la foto de entrega en el celular del motorizado, la app redimensiona la imagen a un máximo de `1024 px` en su lado mayor y la comprime en JPEG/WebP al `70%` de calidad (peso resultante aproximado: **80–120 KB** por foto frente a ~4 MB originales).
2. Se sube con nombre único (`orders/{dateIso}/{orderId}.jpg`) y se guarda su URL en el pedido.
3. Un proceso programado de mantenimiento mensual depura imágenes de pedidos liquidados con más de **30 a 60 días** de antigüedad.

---

## 5. Compilación, Pruebas y Despliegue

Comandos verificados desde la raíz del proyecto (`ColorShop-Delivery-GitHub/`):

```bash
# Ejecutar pruebas unitarias
./gradlew testDebugUnitTest

# Compilar APK de depuración
./gradlew assembleDebug

# Compilar APK de entrega (release)
./gradlew assembleRelease
```

> **Nota técnica importante sobre firma de Release:** En el archivo actual `app/build.gradle.kts` (línea 31), `buildTypes.release` utiliza `signingConfigs.getByName("debug")`. Antes de distribuir la versión `v2.0` en producción (especialmente con Firebase/Google services), se recomienda generar un **keystore propio de producción** (`release.keystore`) y resguardarlo fuera del repositorio Git para poder actualizar las APKs sin reinstalar desde cero.
