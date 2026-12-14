# 01. Marco Legal Vigente en Nicaragua Aplicable al Proyecto ColorShop Delivery

> **Aviso importante:** Este documento tiene carácter informativo y de referencia técnica-jurídica para estructurar correctamente la relación comercial y la operación del software **ColorShop Delivery** en la República de Nicaragua. No sustituye la asesoría personalizada ni la autenticación de documentos ante un Abogado y Notario Público autorizado.

---

## 1. Propósito de este Documento

El desarrollo e implementación de una aplicación móvil empresarial (tanto para el despacho en tienda como para motorizados en ruta) involucra propiedad intelectual sobre el código fuente, manejo de datos personales de clientes y repartidores, validez de comprobantes digitales, contratación privada de servicios tecnológicos y seguridad informática.

En Nicaragua no existe un "Código Único del Software", por lo que el proyecto se rige por la articulación de **seis cuerpos normativos vigentes**, detallados a continuación junto con la forma práctica en que **ColorShop Delivery** los cumple.

---

## 2. Normativa Nicaragüense Aplicable

### 2.1. Ley N.º 312 — *Ley de Derecho de Autor y Derechos Conexos* (y sus reformas)

* **Qué regula:** Protege las obras literarias, artísticas y científicas desde el momento mismo de su creación, incluyendo expresamente a los **programas de cómputo (software)**, su **código fuente**, su **código objeto**, las **interfaces gráficas** y su **documentación técnica** como obras protegidas.
* **Derechos que reconoce:**
  * **Derechos Morales:** Irrenunciables e imprescriptibles (el reconocimiento de quién es el autor del software y la integridad de la obra).
  * **Derechos Patrimoniales:** El derecho exclusivo de reproducir, distribuir, modificar, licenciar o explotar económicamente el software.
* **Registro probatorio (opcional):** Aunque el derecho nace automáticamente al crear el código, la ley contempla la inscripción voluntaria ante la **Oficina Nacional de Derecho de Autor y Derechos Conexos** del Ministerio de Fomento, Industria y Comercio (**MIFIC**) como medio de prueba fehaciente ante terceros.

#### Criterio Crítico: Obra Independiente vs. Relación Laboral
Cuando el desarrollador también colabora o trabaja dentro del establecimiento comercial del cliente, existe un riesgo jurídico frecuente: si no hay contrato escrito, podría discutirse si el programa fue creado bajo subordinación laboral (en cuyo caso los derechos patrimoniales podrían presumirse del empleador).

Para proteger tanto al desarrollador como al cliente con total transparencia, el contrato del proyecto (véase [02_CONTRATO_DESARROLLO_Y_MANTENIMIENTO.md](./02_CONTRATO_DESARROLLO_Y_MANTENIMIENTO.md)) establece expresamente que:
1. El desarrollo de **ColorShop Delivery** se realiza **por cuenta propia, fuera de funciones laborales ordinarias, con herramientas propias y sin subordinación técnica**.
2. El desarrollador conserva la titularidad del código fuente y otorga al cliente una **licencia de uso comercial** (o, si se pactara expresamente otra cosa por escrito, se definiría la cesión correspondiente con su debida contraprestación).

---

### 2.2. Código Civil y Código de Comercio de la República de Nicaragua

* **Qué regulan:** Constituyen la base legal de los contratos privados de prestación de servicios profesionales y locación de obra intelectual entre particulares o comerciantes.
* **Principios aplicables al proyecto:**
  * **Autonomía de la voluntad:** Las partes pueden pactar libremente el alcance técnico, fases de entrega, licenciamiento, mensualidades de administración en la nube y tarifas de cambios menores.
  * **Deslinde frente al Código del Trabajo (MITRAB):** Para evitar que la prestación de servicios de desarrollo y mantenimiento se confunda con una relación laboral encubierta, la relación tecnológica se pacta por **honorarios, entregables y servicio técnico independiente**, sin horario fijo ni subordinación jurídica por este concepto.
  * **Carácter mercantil:** Al tratarse de una herramienta destinada a la operación comercial de una tienda y su logística de entregas, aplican supletoriamente las reglas mercantiles sobre buena fe, cumplimiento de obligaciones y plazos.

---

### 2.3. Ley N.º 787 — *Ley de Protección de Datos Personales* y su Reglamento (Decreto N.º 36-2012)

* **Qué regula:** El tratamiento (recolección, almacenamiento, uso, transmisión y eliminación) de datos personales contenidos en bases de datos físicas o electrónicas dentro de Nicaragua.
* **Datos tratados por ColorShop Delivery:**
  * **Clientes finales:** Nombre o alias de quien recibe, número de teléfono, dirección, coordenadas geográficas (`lat, lng`) y comentarios de entrega.
  * **Motorizados / Repartidores:** Nombre completo, teléfono, placa, modelo de vehículo, documento de identificación opcional y registro de liquidaciones.
  * **Evidencias operativas:** Fotografías de respaldo o entrega de paquetes/recibos.
* **Obligaciones y salvaguardas que implementa el proyecto:**
  1. **Finalidad legítima y proporcional:** Los datos se recopilan únicamente para cotizar el envío, realizar la entrega y cuadrar los cobros del día.
  2. **Derechos ARCO (Acceso, Rectificación, Cancelación y Oposición):** La tienda, como responsable del tratamiento frente a sus clientes, puede editar o eliminar registros de historial y perfiles de repartidores desde la aplicación.
  3. **Principio de minimización y retención limitada:** Las fotografías de respaldo se comprimen y se sujetan a una política de depuración periódica (30 a 60 días tras liquidar el pedido) para evitar acumulación innecesaria de imágenes en la nube.
  4. **Seguridad técnica y segregación de acceso (v2.0):** En la versión conectada, cada motorizado accede únicamente mediante **código/token personal revocable** y solo visualiza los pedidos asignados a él (no el historial completo de la tienda ni las ventas globales).

---

### 2.4. Ley N.º 729 — *Ley de Firma Electrónica* y su Reglamento (Decreto N.º 57-2011)

* **Qué regula:** Otorga validez jurídica y eficacia probatoria a los **mensajes de datos, documentos electrónicos y firmas electrónicas**.
* **Aplicación en ColorShop Delivery:**
  * Los comprobantes digitales generados por la app (recibo PNG del cliente, hoja de despacho del motorizado, reportes de liquidación diaria y bitácora de entregas con fecha/hora) constituyen **mensajes de datos** válidos como respaldo operativo y contable interno.
  * **Diferencia importante:** La ley distingue entre **firma electrónica simple** (ej. aceptación mediante PIN/token en la app o confirmación digital de entrega) y **firma electrónica certificada** (emitida por un prestador acreditado ante la autoridad competente, equivalente a firma manuscrita ante tribunal). ColorShop Delivery utiliza registros electrónicos simples para control operativo y trazabilidad interna; para el contrato legal formal entre las partes se recomienda **firma manuscrita en papel** o firma certificada.

---

### 2.5. Ley N.º 842 — *Ley de Protección de los Derechos de las Personas Consumidoras y Usuarias*

* **Qué regula:** Protege a consumidores y usuarios frente a cláusulas abusivas, falta de información clara sobre precios y garantías, o modificaciones unilaterales de condiciones contratadas.
* **Aplicación en el proyecto (en doble vía):**
  1. **Relación Desarrollador ↔ Cliente:** El contrato detalla con transparencia qué incluye la mensualidad de nube y mantenimiento, cuánto cuesta cada cambio menor (`US$ 10.00`), cuál es el alcance de la garantía técnica (30 días por errores reproducibles) y en qué casos el crecimiento de volumen requeriría escalar la infraestructura.
  2. **Relación Tienda ↔ Cliente final:** La aplicación promueve transparencia comercial mostrando desglose claro de mercadería, tarifa de envío, descuentos preferenciales, recargos y método de pago en el comprobante enviado al comprador.

---

### 2.6. Ley N.º 1042 — *Ley Especial de Ciberdelitos* (y sus reformas)

* **Qué regula:** Sanciona conductas ilícitas realizadas mediante sistemas informáticos, tales como acceso indebido a sistemas, interceptación o alteración maliciosa de datos, suplantación de identidad digital o sabotaje de plataformas.
* **Aplicación práctica:**
  * Protege la integridad del sistema frente a accesos no autorizados (por ejemplo, si un ex-repartidor o tercero intentara ingresar con credenciales revocadas o manipular registros de cobro).
  * Respalda la necesidad de contar con **tokens revocables individuales**, trazabilidad de **quién creó o modificó cada pedido** y prohibición contractual de ingeniería inversa o uso no autorizado de las credenciales del sistema.

---

## 3. Matriz de Cumplimiento Legal del Proyecto

| Norma Nicaragüense | Aspecto que Regula | Cómo lo Cumple ColorShop Delivery |
| :--- | :--- | :--- |
| **Ley N.º 312** (Derecho de Autor) | Autoría del código fuente, APKs y documentación | Contrato escrito de desarrollo independiente con reserva de derechos de autor y licencia de uso comercial al cliente. |
| **Código Civil y Código de Comercio** | Prestación de servicios / obra intelectual sin subordinación | Contrato civil/mercantil por entregables, mensualidad técnica y tarifas claras de cambios menores. |
| **Ley N.º 787** y **Decreto 36-2012** (Datos Personales) | Protección de teléfonos, direcciones, coordenadas y fotos | Control de acceso por roles/tokens, vista restringida para motorizados y depuración periódica de fotos antiguas. |
| **Ley N.º 729** y **Decreto 57-2011** (Firma Electrónica) | Validez de registros digitales y trazabilidad | Registro de usuario creador, marcas de tiempo y comprobantes digitales; contrato principal firmado en físico. |
| **Ley N.º 842** (Consumidores y Usuarios) | Transparencia de precios, alcances y garantías | Alcances por fase, desglose de tarifas en la app y condiciones claras sin cláusulas abusivas. |
| **Ley N.º 1042** (Ciberdelitos) | Prevención de acceso indebido y alteración de datos | Revocación inmediata de tokens, separación de apps (Tienda vs. Motorizado) y bitácora de cambios. |
