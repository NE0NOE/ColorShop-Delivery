# 04. Manual de Usuario y Operación — ColorShop Delivery

Este manual explica paso a paso cómo operar la aplicación actual de tienda (**ColorShop Delivery v1.10.0**) y cómo funcionará el flujo conectado con la nueva sub-aplicación para repartidores (**ColorShop Motorizado v2.0**).

---

# PARTE I — Operación Actual (App Tienda `v1.10.0`)

## 1. Instalación y Permisos Iniciales

1. Descarga el archivo **APK** proporcionado por el desarrollador en el teléfono Android.
2. Al abrirlo, si Android lo solicita, activa **"Permitir instalar aplicaciones de esta fuente"** (en Ajustes de seguridad del dispositivo).
3. Abre **ColorShop Delivery**. La pantalla principal tiene **3 pestañas** deslizables (o accesibles por botones):
   * **Cotizar:** Cálculo de ruta, datos del cliente, cobro y generación de comprobantes.
   * **Historial:** Pedidos del día por fecha, cambio de estado, fotos y liquidación.
   * **Configuración:** Tarifas, tasa de cambio, horarios, catálogo de productos, plantillas y acceso a **Repartidores**.
4. Concede permiso de **Ubicación** e **Internet** para visualizar el mapa y calcular rutas reales por calle.

---

## 2. Cómo Cotizar un Envío (Pantalla "Cotizar")

### A. Ingresar la ubicación del cliente (3 formas)
1. **Directo desde WhatsApp o Google Maps (más rápido):** En WhatsApp, abre la ubicación o enlace que envió el cliente, toca **Compartir** (o abrir enlace) y elige **ColorShop**. La app captura las coordenadas, consulta el nombre del barrio en Managua y extrae el teléfono si venía en el mensaje.
2. **Buscador en la barra superior:** Escribe el barrio, punto de referencia o dirección en Managua y selecciona el resultado.
3. **Toque en el mapa:** Puedes moverte libremente, girar el mapa con **dos dedos** y volver al Norte tocando el botón de **brújula**, o tocar un punto en el mapa para fijar el destino.

### B. Zonas Especiales (fuera de Managua urbana)
Si el destino cae en municipios aledaños (**Ciudad Sandino**, **Ticuantepe**, **Tipitapa**), la app lo detecta automáticamente y muestra un aviso de confirmación para aplicar la tarifa base especial correspondiente en lugar de la tarifa urbana de Managua.

### C. Datos del Cliente y Productos
1. Completa **Nombre del cliente / quién recibe**, **Teléfono**, **Hora aprox. de entrega** y **Comentarios del pedido**.
2. En **Productos / Mercadería**, puedes digitar el monto directo o tocar los chips rápidos del **Catálogo ColorShop** (ej. *Lentes*, *Solución*, *Kit*, *Lágrimas*, *Estuche*) para sumarlos al pedido.

### D. Tarifa de Envío, Recargos y Tarifa Preferencial
* La app calcula la distancia por **Ruta Calles (OSRM)** o **Línea Recta** y muestra el desglose.
* Puedes activar recargos manuales (**Feriado**, **Lluvia / Alta Demanda**, **Fuera de Horario** —este último se detecta automáticamente según el horario configurado—) o ajustar el precio final de envío manualmente.
* **Tarifa Preferencial:** Si el envío supera el umbral configurado (por defecto **C\$ 150**), aparecerá un diálogo sugiriendo aplicar un descuento (por defecto **15%**) para conservar al cliente.

---

## 3. Métodos de Pago, Vueltos y Liquidación

1. Selecciona el método de pago: **Efectivo**, **Transferencia**, **POS / Tarjeta** o **Mixto / Parcial**.
2. Si es **Transferencia** o **Mixto**, elige el banco (**BAC**, **Lafise**, **Banpro**, **Ficohsa**).
3. Si hay cobro en **Efectivo** (C\$, US\$ o Mixto C\$ + US\$):
   * Indica con qué billete pagará el cliente (o usa las sugerencias rápidas).
   * La app calcula automáticamente el **vuelto** según la tasa de cambio configurada (por defecto `36.60`).
   * Selecciona quién entrega el vuelto: **Tienda entrega cambio al motorizado** (se suma a lo que el motorizado debe rendir a tienda) o **Motorizado pone el cambio** (se descuenta de su efectivo en mano).

---

## 4. Enviar Comprobantes por WhatsApp

La aplicación separa estrictamente lo que ve el comprador de las cuentas internas:

* **Para el Cliente (Recibo Oficial):** Muestra productos, tarifa de envío, total, método de pago y datos visibles del repartidor. **Nunca** incluye notas internas de liquidación ni retenciones. Puede enviarse como **Texto WhatsApp** o **Imagen PNG**.
* **Para el Motorizado (Hoja de Despacho):** Incluye dirección, enlace directo clickeable de Google Maps, teléfono del cliente, monto a cobrar y el cuadro claro de **Liquidación** (cuánto retiene de su envío y cuánto entrega o cobra a la tienda).

---

## 5. Historial Diario y Cuadre de Repartidores (Pantalla "Historial")

1. **Calendario por fechas:** Cada día muestra únicamente los envíos de la fecha seleccionada (*Envíos*, *Total*, *Ruta*). Usa las flechas o el calendario para revisar días anteriores.
2. **Estado del pedido:** Cambia entre **En Ruta**, **Entregado** o **Cancelado**.
3. **Foto de respaldo:** Desde el historial puedes adjuntar la foto del comprobante o entrega en cada pedido.
4. **Control de Liquidación:**
   * Marca si el motorizado ya fue liquidado (`Pagado` / `Pendiente`).
   * Revisa el resumen por moneda (`C$` y `US$`) en mano de cada motorizado y genera el **Reporte de Liquidación** en imagen para enviarlo por WhatsApp.

---

## 6. Gestión de Repartidores y Configuración

* **Repartidores (acceso desde Configuración):** Crea, edita o elimina motorizados (nombre, iniciales, placa, teléfono, vehículo, turno). Usa las casillas **`Mostrar nombre`** y **`Mostrar número`** para decidir si esos datos aparecen en el recibo del cliente. Incluye botones de llamada y WhatsApp directo.
* **Configuración:** Permite cambiar nombre y punto de origen de la tienda, tarifa mínima, km incluidos, valor de km extra, tasa de cambio `US$ → C$`, horarios de atención, zonas especiales, catálogo de productos y plantillas de mensajes.

---

# PARTE II — Operación Proyectada Conectada (`v2.0` en Nube + App Motorizado)

Una vez implementadas las Fases A, B y C, el flujo diario funcionará así:

## 1. Ingreso por Código / Token (Tienda y Motorizados)
* **En los 2–3 celulares de la tienda:** Cada persona abre la app e ingresa una única vez su código personal (ej. *Ana*, *María*, *Admin*). Todos ven la misma lista de pedidos actualizándose en vivo y cada pedido muestra quién lo registró (*"Creado por Ana a las 10:15 AM"*).
* **En el celular del motorizado (`ColorShop Motorizado`):** El repartidor instala la app hermana e ingresa el código numérico asignado por la tienda (ej. `5328`). Su sesión queda guardada; si deja de trabajar con la tienda, el administrador revoca su código desde Configuración y pierde acceso de inmediato.

## 2. Nuevos Pagos por Bloques (Permutaciones Fáciles)
* **Pago normal (1 toque):** Seleccionar `Efectivo C$`, `Efectivo US$`, `Transferencia` o `POS` cubre el 100% del total igual que antes.
* **Pago combinado (varias formas/monedas):** Toca **`+ Agregar otro pago`**. Por ejemplo:
  1. Bloque 1: `Transferencia` · `US$ 10` · `BAC` *(la app muestra el restante exacto en C\$ y US\$)*.
  2. Bloque 2: Toca **`+ Completar restante`** → `Efectivo C$` (y si paga con billete grande, calcula el vuelto).

## 3. Flujo Diario en la App `ColorShop Motorizado`
1. **Pestaña "Mis Pedidos":** El motorizado ve únicamente los envíos asignados a él, divididos en **En proceso** y **Entregados**.
2. **Al abrir un pedido:** Ve nombre del cliente, botones rápidos de **Llamar / WhatsApp**, botón **Abrir en Maps / Waze**, comentarios y exactamente cuánto cobrar.
3. **Durante y al finalizar la entrega:**
   * Puede enviar un **comentario rápido a la tienda** (*"Cliente no contesta"*, *"Pide pagar por transferencia"*), el cual aparece al instante en los celulares de tienda.
   * Toca **Marcar Entregado** y puede tomar la **foto de evidencia** (la app la comprime automáticamente para ahorrar datos y espacio).
4. **Pestaña "Mi Cuadre del Día":** Muestra en tiempo real tres cifras claras:
   * **Lo que es de la tienda** (efectivo recaudado a entregar).
   * **Lo que es suyo** (tarifas retenidas de cobros en efectivo).
   * **Lo que la tienda le debe** (tarifas de envíos pagados por transferencia o POS).

---

# PARTE III — Solución Rápida de Problemas

| Problema | Causa probable | Solución |
| :--- | :--- | :--- |
| No aparece ruta en calles | Sin conexión a internet o servidor OSRM lento | La app cambia automáticamente a **Línea Recta ajustada** para no detener la cotización; vuelve a intentar cuando regrese la señal. |
| La ubicación compartida cae fuera de Nicaragua | Texto de dirección ambiguo | Usa el pin directo en mapa o pide al cliente enviar su **ubicación actual** por WhatsApp en lugar de texto escrito. |
| No abre Google Maps desde el comprobante | Permiso o enlace bloqueado | Verifica que Google Maps esté instalado en el teléfono y actualizado. |
| Un motorizado ya no labora con la tienda (`v2.0`) | Sigue teniendo su token anterior | Entra a **Repartidores** en la App Tienda y toca **Revocar / Regenerar código**; el dispositivo anterior cerrará sesión al instante. |
