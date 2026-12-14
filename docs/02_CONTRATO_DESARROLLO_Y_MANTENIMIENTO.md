# CONTRATO PRIVADO DE DESARROLLO DE SOFTWARE, LICENCIA DE USO, SERVICIO EN LA NUBE Y MANTENIMIENTO TÉCNICO

En la ciudad de Managua, República de Nicaragua, a los **[DÍA]** días del mes de **[MES]** del año **[AÑO]**, comparecen a celebrar el presente Contrato Privado:

**POR UNA PARTE:**
**[NOMBRE COMPLETO DEL DESARROLLADOR]**, mayor de edad, **[estado civil]**, **[profesión u oficio: Desarrollador de Software / Ingeniero en Sistemas]**, de nacionalidad nicaragüense, con cédula de identidad número **[001-XXXXXX-XXXXA]**, del domicilio de **[ciudad/barrio y dirección]**, correo electrónico **[correo@ejemplo.com]** y teléfono **[+505 XXXX-XXXX]**, a quien en lo sucesivo se le denominará **"EL DESARROLLADOR"**.

**POR OTRA PARTE:**
**[NOMBRE COMPLETO DEL PROPIETARIO O REPRESENTANTE]**, mayor de edad, **[estado civil]**, **[profesión u oficio / comerciante]**, de nacionalidad nicaragüense, con cédula de identidad número **[001-XXXXXX-XXXXB]**, actuando en nombre propio y/o en representación del negocio denominado comercialmente **"ColorShop"** (con número RUC **[COMPLETAR SI APLICA / N/A]**), ubicado en **[dirección física de la tienda en Managua]**, correo electrónico **[correo@cliente.com]** y teléfono **[+505 XXXX-XXXX]**, a quien en lo sucesivo se le denominará **"EL CLIENTE"**.

Ambas partes, reconociéndose mutuamente la capacidad legal suficiente para contratar y obligarse conforme a las leyes de la República de Nicaragua, convienen en celebrar el presente Contrato al tenor de las cláusulas siguientes:

---

## CLÁUSULA PRIMERA: OBJETO DEL CONTRATO

El presente contrato tiene por objeto regular las condiciones bajo las cuales **EL DESARROLLADOR**:

1. Formaliza el licenciamiento de uso de la aplicación Android denominada **"ColorShop Delivery"** en su versión base actual (**v1.10.0**), destinada a la cotización de envíos, cálculo de rutas, gestión de motorizados, comprobantes y liquidación de cuentas.
2. Desarrollará e implementará la actualización evolutiva (**v2.0**) para conectar múltiples dispositivos de la tienda en tiempo real mediante infraestructura en la nube e incorporar la sub-aplicación móvil Android **"ColorShop Motorizado"**.
3. Prestará el servicio mensual de administración del entorno en la nube, respaldo de datos y mantenimiento técnico preventivo y correctivo, así como cambios menores bajo demanda, conforme a los alcances y tarifas pactados en este documento.

---

## CLÁUSULA SEGUNDA: NATURALEZA CIVIL-MERCANTIL E INDEPENDENCIA (DESLINDE LABORAL)

Las partes declaran expresamente que el presente acuerdo es de naturaleza estrictamente **civil y mercantil** de servicios profesionales y obra intelectual, regido por el Código Civil, el Código de Comercio y demás leyes aplicables de la República de Nicaragua.

En particular, si **EL DESARROLLADOR** llegase a mantener o hubiera mantenido algún vínculo de colaboración o trabajo ordinario dentro del establecimiento comercial de **EL CLIENTE** en actividades distintas al desarrollo de software, ambas partes reconocen y dejan constancia expresa de que:

1. La creación, programación, arquitectura, código fuente y evolución de **"ColorShop Delivery"** y **"ColorShop Motorizado"** se realizan de manera **totalmente independiente, por cuenta propia, con recursos y herramientas propias de EL DESARROLLADOR y fuera de funciones laborales ordinarias o subordinación jerárquica**.
2. Los honorarios, mensualidades de servicio en la nube y tarifas por cambios aquí pactados no constituyen salario, ni prestaciones laborales, ni generan relación de dependencia laboral respecto al servicio tecnológico.

---

## CLÁUSULA TERCERA: PROPIEDAD INTELECTUAL Y LICENCIA DE USO (LEY N.º 312)

De conformidad con la **Ley N.º 312, Ley de Derecho de Autor y Derechos Conexos**:

1. **Titularidad del Código Fuente:** **EL DESARROLLADOR** es el autor único y legítimo titular de los derechos morales y patrimoniales sobre el código fuente, código objeto, librerías, arquitectura de base de datos, plantillas e interfaces de **ColorShop Delivery** y **ColorShop Motorizado**.
2. **Licencia de Uso Comercial:** Mediante el pago de los honorarios y cumplimiento del presente contrato, **EL DESARROLLADOR** otorga a **EL CLIENTE** una **licencia de uso comercial no exclusiva e intransferible** para operar las aplicaciones instaladas (archivos APK) exclusivamente en los dispositivos autorizados de su negocio (**ColorShop**) y de los motorizados asignados a sus entregas.
3. **Restricciones:** **EL CLIENTE** no podrá vender, sublicenciar, alquilar, ceder a terceros competidores, descompilar ni realizar ingeniería inversa sobre los archivos APK ni sobre las credenciales técnicas del servicio en la nube.

> *Nota opcional para las partes:* En caso de que **EL CLIENTE** deseare adquirir la cesión total y exclusiva de los derechos patrimoniales del código fuente en el futuro, ello requerirá un convenio escrito separado con su respectiva valoración económica, dado que las tarifas preferenciales del presente contrato corresponden únicamente a una licencia de uso y servicio técnico.

---

## CLÁUSULA CUARTA: ALCANCE TÉCNICO Y FASES DE ENTREGA

El desarrollo y evolución del sistema comprende las siguientes etapas:

* **Fase 0 — Base Operativa Actual (Entregada / v1.10.0):** Cotizador con mapas OpenStreetMap/OSRM en Managua, detección de zonas especiales, tarifa preferencial, catálogo rápido de productos, generación de recibos (texto e imagen PNG) diferenciados para cliente y motorizado, gestión de repartidores e historial diario local.
* **Fase A — Motor Flexible de Pagos Combinados (Pagos por Bloques):** Reemplazo del esquema rígido de métodos de pago por un modelo modular por bloques/partidas que permite combinar libremente efectivo (C\$ y/o US\$), transferencia bancaria y POS en un mismo pedido, calculando automáticamente el saldo pendiente, vueltos y liquidación exacta.
* **Fase B — Sincronización en la Nube y Trazabilidad Multi-Celular (Tienda):** Conexión en tiempo real para **2 a 3 celulares autorizados de la tienda** (hasta un máximo de 5 en plan base), inicio de sesión mediante **código/token personal**, sincronización en vivo de pedidos, motorizados y configuración, y registro automático de trazabilidad (*qué usuario creó o actualizó cada pedido*).
* **Fase C — Sub-Aplicación Android "ColorShop Motorizado":** APK independiente para repartidores Android con acceso mediante **código/token personal revocable**, listado exclusivo de pedidos asignados (*En proceso* vs. *Entregados*), enlace directo a Google Maps/Waze, cambio de estado en tiempo real, comentarios hacia la tienda, captura de foto de entrega comprimida automáticamente y pantalla de **Cuadre del Día** (*monto para la tienda, monto retenido para el motorizado y monto que la tienda le debe*).

---

## CLÁUSULA QUINTA: HONORARIOS, MENSUALIDAD DE NUBE Y TARIFAS DE CAMBIOS

En consideración a la relación de confianza y cercanía entre las partes, se pactan las siguientes tarifas preferenciales en dólares de los Estados Unidos de América (**US\$**), pagaderos en efectivo o transferencia bancaria en dólares o su equivalente en córdobas al tipo de cambio oficial del Banco Central de Nicaragua:

### 5.1. Honorarios por Desarrollo e Implementación (Pago Inicial / por Fases)
* **Monto total acordado por la actualización v2.0 (Fases A, B y C):** **US\$ [COMPLETAR MONTO, ej. 0.00 / monto simbólico o acordado]**
* **Forma de pago:** **[COMPLETAR, ej. 50% al iniciar y 50% al entregar la Fase C funcionando / pago contra entrega de cada fase]**.

### 5.2. Servicio Mensual en la Nube y Mantenimiento Técnico
* **Tarifa mensual preferencial:** **US\$ [ELEGIR: 15.00 ó 20.00] dólares mensuales**, pagaderos dentro de los primeros **[5]** días de cada mes (o el día **[XX]** de cada mes).
* **Qué INCLUYE esta mensualidad:**
  1. Administración, monitoreo y mantenimiento de la infraestructura en la nube (base de datos en tiempo real, autenticación por tokens y almacenamiento de imágenes).
  2. Respaldos periódicos de seguridad de la información operativa y limpieza/depuración programada de fotografías antiguas (ej. mayores a 30–60 días) para mantener óptimo el rendimiento y el espacio.
  3. Corrección de fallos técnicos o errores reproducibles (*bugs*) propios de la aplicación.
  4. Soporte técnico remoto vía WhatsApp o llamada en horario laboral acordado (ej. Lunes a Sábado de 9:00 a.m. a 5:00 p.m.) para altas/bajas de tokens, cambios de celular de un repartidor o dudas de uso.

### 5.3. Cambios Mínimos y Nuevas Funcionalidades
* **Cambios Mínimos / Ajustes Menores:** **US\$ 10.00 dólares por cada solicitud**, aplicables cuando **EL CLIENTE** solicite modificaciones que no sean corrección de errores, tales como: agregar o quitar un banco, modificar textos fijos o diseño menor de recibos, ajustar parámetros de pantalla, añadir un campo simple o generar una nueva compilación de APK por cambio de reglas visuales.
* **Módulos Nuevos o Mejoras Mayores:** Toda nueva funcionalidad de mediana o alta complejidad (por ejemplo: panel web de escritorio, facturación electrónica, módulo de inventario completo, rastreo GPS continuo en tiempo real o integración con pasarelas de pago) no está incluida en la mensualidad ni en la tarifa de cambio menor, y deberá cotizarse y aprobarse por escrito antes de su ejecución.

### 5.4. Límites de Operación en Capa Estándar de Nube
La mensualidad pactada en el punto 5.2 está dimensionada para la operación normal del negocio dentro de las cuotas gratuitas o estándar de los proveedores de nube (hasta **[5]** usuarios de tienda y **[10]** motorizados activos, con fotografías comprimidas y depuración periódica). Si el volumen de pedidos, usuarios o almacenamiento de **EL CLIENTE** creciera al punto de requerir un plan de pago superior del proveedor externo (Firebase / Supabase), **EL DESARROLLADOR** notificará previamente a **EL CLIENTE** con los comprobantes del consumo para ajustar la mensualidad en la proporción real de dicho costo externo.

### 5.5. Mora en el Pago Mensual
En caso de atraso superior a **[15]** días calendario en el pago de la mensualidad sin acuerdo previo, **EL DESARROLLADOR** podrá suspender temporalmente la sincronización en la nube o el soporte técnico hasta que se regularice el saldo, manteniendo intactos los datos durante al menos **[30]** días adicionales.

---

## CLÁUSULA SEXTA: OBLIGACIONES DE LAS PARTES

**Obligaciones de EL DESARROLLADOR:**
1. Entregar las versiones funcionales (APKs) y su documentación técnica y manual de usuario.
2. Mantener la confidencialidad sobre la información comercial de **EL CLIENTE**.
3. Actuar con diligencia técnica razonable para resolver fallas críticas que impidan operar el despacho diario.

**Obligaciones de EL CLIENTE:**
1. Designar a las personas responsables de la tienda para el uso de los tokens administrativos y de despacho.
2. Custodiar adecuadamente sus teléfonos, códigos/tokens de acceso y revocar de inmediato el token de cualquier motorizado o colaborador que deje de prestar servicios.
3. Verificar la exactitud de los precios de productos, tasas de cambio, tarifas y montos digitados por su personal antes de confirmar o liquidar pedidos.
4. Cumplir puntualmente con los pagos acordados.

---

## CLÁUSULA SÉPTIMA: CONFIDENCIALIDAD Y PROTECCIÓN DE DATOS (LEY N.º 787)

En cumplimiento de la **Ley N.º 787, Ley de Protección de Datos Personales**, y su Reglamento:

1. Toda información de clientes finales (nombres, teléfonos, direcciones, coordenadas), motorizados y movimientos financieros almacenada en el sistema pertenece exclusivamente a **EL CLIENTE**.
2. **EL DESARROLLADOR** tratará dicha información únicamente para fines de administración técnica, soporte y respaldo, quedándole prohibido divulgarla, venderla o utilizarla para fines propios o de terceros.
3. **EL CLIENTE** es responsable ante sus clientes y motorizados de recabar y usar sus datos exclusivamente para la gestión logística de entregas.

---

## CLÁUSULA OCTAVA: GARANTÍA Y LIMITACIÓN DE RESPONSABILIDAD

1. **Garantía Técnica:** Cada entrega de fase cuenta con **treinta (30) días calendario** de garantía para corrección sin costo adicional de cualquier defecto de programación reproducible respecto a las especificaciones acordadas.
2. **Exclusiones:** **EL DESARROLLADOR** no será responsable por interrupciones o fallas derivadas de:
   * Falta de conexión a internet, datos móviles o energía eléctrica en los teléfonos de la tienda o motorizados.
   * Caídas o cambios unilaterales en servicios gratuitos de terceros utilizados por la app (OpenStreetMap, OSRM, Nominatim, Google Maps, WhatsApp o el proveedor de nube).
   * Pérdida de datos por formateo de teléfonos antes de sincronizar o instalación del software en dispositivos no autorizados/alterados.
   * Errores humanos al digitar montos, direcciones o confirmar entregas.
3. **Tope de Responsabilidad:** En ningún caso la responsabilidad económica total de **EL DESARROLLADOR** frente a **EL CLIENTE** por cualquier reclamo relacionado con este contrato excederá el monto efectivamente pagado por **EL CLIENTE** durante los últimos **[3]** meses de servicio.

---

## CLÁUSULA NOVENA: VIGENCIA, TERMINACIÓN Y PORTABILIDAD DE DATOS

1. El servicio mensual de nube y mantenimiento tendrá vigencia mensual renovable automáticamente, pudiendo cualquiera de las partes darlo por terminado mediante aviso escrito (incluyendo mensaje formal por WhatsApp o correo) con al menos **quince (15) días calendario** de anticipación.
2. En caso de terminación estando al día con los pagos, **EL DESARROLLADOR** entregará a **EL CLIENTE**, dentro de los **10 días hábiles** siguientes, una exportación del historial de pedidos en formato estándar (**JSON o CSV**).

---

## CLÁUSULA DÉCIMA: RESOLUCIÓN DE CONFLICTOS Y JURISDICCIÓN

Cualquier divergencia surgida de la interpretación o cumplimiento del presente contrato será resuelta en primera instancia mediante **arreglo directo y diálogo amistoso** entre las partes en un plazo de diez (10) días. De no lograrse acuerdo, las partes se someten a la jurisdicción de los **Juzgados competentes de la ciudad de Managua, República de Nicaragua**, rigiéndose por la legislación nicaragüense vigente.

En fe de lo anterior, leen, ratifican y firman el presente contrato en dos tantos de un mismo tenor y valor, en la ciudad de Managua, el **[DÍA]** de **[MES]** de **[AÑO]**.

<br>

| POR EL DESARROLLADOR | POR EL CLIENTE |
| :--- | :--- |
| <br><br>________________________________________ | <br><br>________________________________________ |
| **Nombre:** [NOMBRE COMPLETO] | **Nombre:** [NOMBRE COMPLETO] |
| **Cédula:** [001-XXXXXX-XXXXA] | **Cédula:** [001-XXXXXX-XXXXB] |
| **Rol:** Desarrollador Independiente | **Negocio:** ColorShop |

---
---

# ANEXO A: ACTA DE ENTREGA, PRUEBAS Y ACEPTACIÓN DEL SOFTWARE

**Proyecto:** ColorShop Delivery / ColorShop Motorizado
**Fecha de entrega:** [DÍA / MES / AÑO]
**Versión / Fase entregada:** [ ] Fase 0 (v1.10.0)   [ ] Fase A (Pagos por Bloques)   [ ] Fase B (Nube Tienda)   [ ] Fase C (App Motorizado)

## Lista de Verificación Funcional (Pruebas en Dispositivo Real)

* [ ] Instalación correcta del APK en los teléfonos Android designados.
* [ ] Inicio de sesión mediante código/token de usuario verificado.
* [ ] Cotización de rutas, zonas especiales y cálculo de tarifas funcionando.
* [ ] Registro correcto de métodos de pago y cálculo de vueltos/liquidación.
* [ ] Sincronización en tiempo real entre dispositivos de tienda *(aplica desde Fase B)*.
* [ ] Recepción de pedidos, cambio de estado, comentarios, foto comprimida y cuadre en App Motorizado *(aplica desde Fase C)*.
* [ ] Entrega de documentación técnica y manual de usuario.

**Observaciones (si existen):**
_________________________________________________________________________________
_________________________________________________________________________________

Con la firma de la presente Acta, **EL CLIENTE** recibe a satisfacción la fase arriba marcada, iniciando a partir de esta fecha el período de garantía técnica de 30 días calendario sobre la misma.

<br>

| ENTREGA (EL DESARROLLADOR) | RECIBE CONFORME (EL CLIENTE) |
| :--- | :--- |
| <br><br>________________________________________ | <br><br>________________________________________ |
| **Nombre:** [NOMBRE COMPLETO] | **Nombre:** [NOMBRE COMPLETO] |
| **Fecha:** [ / / ] | **Fecha:** [ / / ] |
