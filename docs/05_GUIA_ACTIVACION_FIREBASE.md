# 05. Guía Rápida de Activación en Firebase (Capa Gratuita Spark — \$0/mes)

Esta guía te permite conectar **ColorShop Delivery (Tienda)** y **ColorShop Motorizado** a **Firebase Firestore** en menos de 5 minutos sin ingresar tarjeta de crédito.

> **Nota:** Si aún no has colocado `google-services.json`, ambas apps compilan y funcionan en **Modo Local de prueba** para que puedas verificar pantallas y cálculos de pagos por bloques antes de conectar la nube.

---

## Paso 1: Crear el proyecto en Firebase Console

1. Entra a [https://console.firebase.google.com](https://console.firebase.google.com) con tu cuenta de Google.
2. Haz clic en **Agregar proyecto** → nómbralo por ejemplo **`colorshop-delivery`** → desactiva Google Analytics si no lo necesitas → **Crear proyecto** (Plan **Spark** gratuito).

---

## Paso 2: Registrar las 2 Apps Android en el mismo proyecto

Dentro del proyecto recién creado, haz clic en el ícono de **Android** para agregar dos aplicaciones (ambas van en el **mismo proyecto** para compartir la misma base de datos):

1. **App 1 — Tienda:**
   * **Nombre del paquete Android (`applicationId`):** `com.rapiflete.delivery`
   * **Sobrenombre:** `ColorShop Tienda`
2. **App 2 — Motorizado:**
   * **Nombre del paquete Android (`applicationId`):** `com.rapiflete.delivery.motorizado`
   * **Sobrenombre:** `ColorShop Motorizado`

3. Descarga el archivo **`google-services.json`** (al tener ambas apps registradas en el mismo proyecto, el `google-services.json` incluye ambos `client_info`).
4. Copia ese archivo en:
   `ColorShop-Delivery-GitHub/app/google-services.json`

---

## Paso 3: Activar Authentication (Anónimo) y Firestore Database

1. En el menú izquierdo de Firebase Console ve a **Compilación → Authentication**:
   * Haz clic en **Comenzar**.
   * En **Proveedores de acceso**, habilita **Anónimo (Anonymous)** y guarda. *(La app lo usa de forma silenciosa para autenticar el dispositivo antes de validar el código/token de 4 dígitos).*
2. En el menú izquierdo ve a **Compilación → Firestore Database**:
   * Haz clic en **Crear base de datos**.
   * Selecciona ubicación cercana (ej. `us-central1` o `nam5`), elige **Iniciar en modo de producción** y crea la base.
3. Ve a la pestaña **Reglas (Rules)** dentro de Firestore:
   * Copia el contenido completo del archivo **`firestore.rules`** de la raíz del proyecto y publícalo (botón **Publicar**).
   * *(Opcional por CLI: `npx -y firebase-tools@latest deploy --only firestore`)*

---

## Paso 4: Compilar los 2 APKs listos para probar

Desde la raíz `ColorShop-Delivery-GitHub/` (con JDK 17):

```bash
./gradlew assembleTiendaDebug assembleMotorizadoDebug
```

Los APKs quedan en:
* **Tienda (2–3 celulares):** `app/build/outputs/apk/tienda/debug/app-tienda-debug.apk`
* **Motorizados:** `app/build/outputs/apk/motorizado/debug/app-motorizado-debug.apk`

---

## Paso 5: Primer Inicio y Prueba en 2 Celulares

1. **En el primer celular de Tienda:** Abre *ColorShop Delivery* e ingresa el código inicial **`1001`** (Admin Principal).
   * La app creará automáticamente en Firestore los accesos iniciales (`1001` Admin, `1002` Caja 1, `5328` Walter), los repartidores, la configuración y migrará tus últimos pedidos locales.
2. **En los otros celulares de Tienda:** Entra a **Configuración → Equipo de Tienda y Nube**, crea los códigos para cada persona (ej. *Ana*, *María*) y dales su código.
3. **En el celular del Motorizado:** Abre *ColorShop Motorizado* e ingresa **`5328`** (Walter) o el código del repartidor que hayas creado en **Repartidores**.
4. **Prueba en vivo:** Crea un pedido desde Tienda asignado a Walter y verás que aparece al instante en *ColorShop Motorizado*; márcalo como **Entregado** o envía un **comentario** desde Motorizado y verás la actualización en vivo en los celulares de Tienda.
