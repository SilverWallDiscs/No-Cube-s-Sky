# No Cube's Sky — Roadmap maestro

> **Visión:** transformar Minecraft Java en la base de un universo voxel explorable: planetas con superficies cuadradas y finitas, continuidad al recorrer sus bordes, generación procedural propia, atmósferas y órbitas, sistemas solares y galaxias. El jugador viajará entre todos esos lugares sin cambiar de dimensión durante el viaje.

**Estado inicial:** el repositorio comenzó vacío.  
**Estado actual del documento:** planificación; ninguna fase está implementada ni se considera completada.  
**Regla de progreso:** una fase solo se cierra cuando existe una build descargable, pruebas satisfactorias y CI aprobado. Compilar no es suficiente.

---

## 1. La experiencia que queremos construir

No Cube's Sky no será un mod que simplemente añade planetas como destinos de teletransporte. Será un sistema que controla cómo se definen, generan, almacenan, cargan, representan y recorren los lugares de un universo.

La experiencia final deberá permitir:

- Comenzar en la superficie de un planeta generado proceduralmente.
- Explorar un planeta finito con una superficie organizada en regiones cuadradas.
- Cruzar sus bordes y continuar la exploración sin encontrar un límite exterior.
- Descubrir biomas, océanos, montañas, cuevas, recursos, estructuras, flora y fauna propias de cada planeta.
- Ascender desde la superficie hasta la atmósfera, la órbita y el espacio profundo.
- Ver el planeta de origen alejarse y el planeta de destino acercarse.
- Volar entre planetas de un sistema solar.
- Viajar entre sistemas estelares y galaxias.
- Aterrizar, explorar, despegar y volver a viajar sin cambiar de dimensión.
- Jugar en solitario o en un servidor dedicado, con el servidor como autoridad sobre el universo y el estado de los jugadores.

### Qué significa «sin cambiar de dimensión»

La regla de diseño es que un viaje entre planetas no debe cambiar al jugador de dimensión, ni crear una dimensión de Minecraft por planeta o por sistema solar. El universo tendrá un único espacio de juego activo. Los planetas lejanos se representarán visualmente y sus chunks se materializarán cuando sea necesario.

Se puede investigar si conviene que ese único espacio sea el Overworld o un único tipo de mundo propio. Lo que queda descartado es usar una dimensión distinta como mecanismo para viajar a cada planeta.

---

## 2. Decisiones conceptuales importantes

Estas distinciones deben quedar claras antes de implementar el motor.

### 2.1 Superficie cuadrada y «dar la vuelta al planeta»

Hay más de una forma de conseguirlo. No son equivalentes:

1. **Cuadrado plano con bordes conectados:** el norte se conecta con el sur y el este con el oeste. El jugador puede caminar indefinidamente y regresar al punto de partida, pero la superficie es plana. Matemáticamente se comporta como un toro, no como una esfera.
2. **Planeta de seis caras cuadradas:** las seis caras de un cubo están conectadas. El jugador recorre una cara y pasa a la cara adyacente. Cada cara usa una cuadrícula cuadrada, pero hay que cambiar orientación al cruzar una arista.
3. **Cubo-esfera:** se conservan seis parches cuadrados como sistema de coordenadas, pero se proyectan sobre una superficie aproximadamente esférica. Es la opción más cercana a un planeta de No Man's Sky: gravedad radial y posibilidad de rodearlo físicamente.

**Plan de desarrollo:** primero construir una topología de cuadrado con bordes conectados para probar generación periódica, límites y continuidad. La arquitectura debe abstraer la topología para no quedar atada a ella. Después se investigará e implementará el modo de seis caras/cubo-esfera como objetivo de evolución. La elección final del primer planeta jugable se confirma en la Fase 0.

No se debe llamar «esférico» a un mapa plano con wrap-around. Si el prototipo inicial usa una superficie plana, esa limitación debe ser explícita.

### 2.2 Un universo lógico, un espacio local de Minecraft

Minecraft no debe recibir las distancias reales entre estrellas como coordenadas de bloques. Un número gigantesco de bloques no resuelve el problema: los chunks, la precisión numérica, las entidades, la cámara y la carga de mundo tienen límites prácticos.

Se separarán tres conceptos:

- **Identidad universal:** galaxia, sistema, planeta, región y coordenada dentro de ese objeto.
- **Coordenada lógica/universal:** ubicación dentro del universo simulado, con precisión y escala independientes de los bloques de Minecraft.
- **Coordenada local:** posición limitada que el motor de Minecraft utiliza para entidades, colisiones, cámara y chunks actualmente materializados.

Se utilizará un sistema de recentrado del origen (*floating origin*) cuando sea necesario. El jugador puede avanzar enormes distancias lógicas sin que Minecraft tenga que representar esas distancias con millones o billones de bloques.

### 2.3 Planetas materializados bajo demanda

No se intentará mantener todos los planetas y sus chunks cargados a la vez.

- Los planetas cercanos se materializan como terreno voxel normal.
- Las zonas próximas al jugador o a la nave se cargan anticipadamente.
- Los planetas lejanos se representan con modelos de bajo detalle.
- Los sistemas no visitados se describen mediante datos, no mediante chunks.
- Los cambios realizados en un planeta se guardan por identidad de planeta y región.
- Al regresar se restaura el terreno modificado, las entidades persistentes y los estados relevantes.

Este diseño exige una solución deliberada para el almacenamiento de chunks. Las coordenadas de Minecraft por sí solas no identifican un chunk universal si se reutilizan las mismas regiones locales para planetas diferentes.

### 2.4 Generación propia, no solo biomas personalizados

La intención es controlar la generación de la superficie y del espacio. No basta con registrar biomas nuevos sobre un Overworld normal.

Cada planeta tendrá una definición determinista con semilla, tamaño, topología, terreno, biomas, clima, recursos, estructuras, atmósfera, gravedad y versión del generador.

### 2.5 Altura vertical

La altura de Minecraft no equivale a la distancia universal. El mundo tendrá un rango vertical configurable y probado. La atmósfera, la órbita y el espacio profundo se modelarán como regiones lógicas y jugables dentro del mismo mundo activo.

No se prometerá altura infinita. Se buscará un rango amplio y viable, sin romper iluminación, guardado, generación, colisiones ni compatibilidad.

---

## 3. Stack técnico inicial y política de dependencias

El repositorio estaba vacío, por lo que no existía una versión que pudiera confirmarse leyendo sus archivos. Como punto de partida recomendado, se propone:

| Elemento | Propuesta inicial |
|---|---|
| Minecraft Java | 26.4.1 |
| Loader | Fabric |
| Java | 25 |
| Fabric Loader | 0.20.1, sujeto a verificación para el parche exacto |
| Fabric Loom | 1.19, sujeto a la plantilla vigente |
| Gradle | 9.8, sujeto a la plantilla vigente |
| API principal | Fabric API compatible con la versión exacta |
| Lenguaje | Java |
| Mappings | los nombres oficiales disponibles para la versión seleccionada |

Esta propuesta no se considerará contrato hasta completar la Fase 0. La documentación de Fabric para 26.4 señala Loom 1.19, Gradle 9.8 y Fabric Loader 0.20.1 como referencias de ese lanzamiento. La versión exacta de Minecraft y cada dependencia se volverán a verificar antes de crear el proyecto.

### 3.1 APIs y librerías que se deben evaluar

La regla será aprovechar las APIs existentes antes de escribir sistemas duplicados, pero no añadir dependencias por popularidad. Cada dependencia deberá justificar su función, compatibilidad, licencia, mantenimiento, coste de rendimiento y comportamiento en servidor.

| Tecnología | Posible uso | Decisión inicial |
|---|---|---|
| Fabric API | Eventos, networking, registro, hooks e integración con Minecraft | Base del proyecto si se mantiene Fabric |
| Fabric Loader / Fabric Loom | Carga del mod y entorno de desarrollo | Base del proyecto |
| Minecraft vanilla APIs | Generación de chunks, registries, guardado, entidades, datos y paquetes | Preferirlas cuando sean suficientes |
| Mixins | Intervenir en partes internas del motor que no tengan un hook público | Usar solo cuando sea imprescindible, documentando cada punto |
| Cardinal Components API | Datos persistentes/sincronizados adjuntos a jugadores, mundos u objetos | Candidata opcional; comprobar si las APIs vanilla cubren cada caso |
| Fabric Rendering API | Renderizado custom y compatibilidad con optimizaciones gráficas | Investigar primero para cielo, estrellas y objetos celestes |
| JOML y utilidades ya incluidas por Minecraft | Vectores, matrices y transformaciones | Reutilizar dependencias del juego; evitar duplicarlas |
| Bibliotecas de configuración | Configuración de cliente/servidor | Elegir solo si ahorra código real y soporta la versión |
| Bibliotecas de animación | Animación de naves, fauna y entidades | Evaluar cuando existan modelos y entidades reales |
| Sodium / Iris | Compatibilidad con renderizado optimizado y shaders | Matriz de pruebas, nunca requisito para jugar |
| Herramientas de profiling | Medición de ticks, memoria, generación y renderizado | Usar durante desarrollo y CI cuando sea posible |

### 3.2 Mods existentes que pueden servir de referencia

No se asumirán como dependencias obligatorias. Se debe verificar la versión compatible antes de cada integración.

- **CubicChunks:** referencia conceptual para estudiar alturas y secciones verticales. La publicación consultada se orienta a versiones antiguas y Forge; no se debe asumir que sirve como base para un proyecto Fabric moderno.
- **Valkyrien Skies:** referencia para física y entidades/naves móviles. La compatibilidad pública consultada llega a versiones anteriores a la versión objetivo propuesta; no será un requisito del núcleo.
- **GravityChanger / Gravity API:** referencia para estudiar cambios de orientación de gravedad. Cambiar entre seis ejes no resuelve por sí solo una gravedad radial y continua de planeta esférico.
- **Cardinal Components API:** candidata real para datos adjuntos; existe una publicación que declara compatibilidad con Minecraft 26.4.
- **Fabric API:** base natural para el proyecto Fabric y sus hooks, networking y renderizado.

Si una dependencia no está publicada para la versión exacta de Minecraft, no se forzará con un JAR de otra versión. Se buscará una alternativa, se implementará una capa propia o se pospondrá la integración.

### 3.3 Política de dependencias

- [ ] Preferir API oficial de Minecraft/Fabric antes de añadir otra librería.
- [ ] No depender de un mod de contenido para que el núcleo del universo funcione.
- [ ] Mantener opcionales las integraciones con mods de terceros.
- [ ] No distribuir bibliotecas sin comprobar sus licencias.
- [ ] Fijar versiones reproducibles; evitar rangos flotantes.
- [ ] Probar dependencias tanto en cliente como en servidor dedicado.
- [ ] Aislar las integraciones detrás de interfaces/adaptadores.
- [ ] Documentar qué funcionalidades se desactivan si una integración opcional no está instalada.
- [ ] No copiar código de otros proyectos sin revisar licencia y atribución.
- [ ] No sacrificar estabilidad del mundo por incorporar una API experimental.

---

## 4. Roadmap por fases

### Fase 0 — Especificación y decisiones técnicas

**Objetivo:** cerrar las decisiones que condicionan toda la arquitectura.

- [ ] Confirmar versión objetivo de Minecraft.
- [ ] Confirmar Fabric u otro loader.
- [ ] Confirmar versión de Java y toolchain.
- [ ] Confirmar mappings y configuración de Gradle.
- [ ] Definir si el universo se alojará en el Overworld o en una única dimensión propia.
- [ ] Confirmar que nunca habrá cambio de dimensión al viajar entre planetas.
- [ ] Decidir el primer tipo de superficie: cuadrado con wrap-around o seis caras conectadas.
- [ ] Mantener diseñada la extensión a cubo-esfera.
- [ ] Definir tamaño de planeta de prueba y tamaño máximo configurable.
- [ ] Definir rango de altura del mundo.
- [ ] Definir escalas de planeta, sistema y galaxia para el gameplay.
- [ ] Definir cantidad de chunks/regiones permitidos alrededor del jugador.
- [ ] Definir política de compatibilidad con mods de optimización.
- [ ] Definir objetivos iniciales de TPS, memoria y tiempo de carga.
- [ ] Crear un glosario de universo, galaxia, sistema, estrella, planeta, luna, órbita y sector.
- [ ] Registrar riesgos técnicos y decisiones pendientes en documentos ADR.

**Criterios de aceptación:**

- Existe una especificación de arquitectura versionada.
- Stack y versiones exactas fijados.
- La topología inicial está elegida explícitamente.
- Se conoce qué puntos necesitan API pública y cuáles pueden requerir Mixin.
- No se inicia una reescritura masiva sin prototipos de viabilidad.

### Fase 1 — Estructura base, build y CI

**Objetivo:** tener un mod instalable y una cadena de compilación reproducible.

- [ ] Crear proyecto Fabric con la plantilla adecuada para la versión.
- [ ] Configurar Gradle, Loom y repositorios.
- [ ] Crear entrypoints de cliente y servidor.
- [ ] Registrar metadata y recursos.
- [ ] Crear paquetes separados para core, universe, planet, worldgen, space, network, client y data.
- [ ] Añadir GitHub Actions para compilar en push y pull request.
- [ ] Publicar JAR de desarrollo/CI como artifact.
- [ ] Añadir validación de recursos y metadata.
- [ ] Añadir pruebas unitarias para lógica independiente de Minecraft.
- [ ] Documentar cómo compilar, instalar y probar.

**Criterios de aceptación:**

- Arranca cliente limpio.
- Arranca servidor dedicado limpio.
- El mod se identifica correctamente.
- CI está aprobado.
- Existe un JAR descargable y se verifica su SHA-256.

### Fase 2 — Laboratorio de compatibilidad y prototipos críticos

**Objetivo:** comprobar los límites reales del motor antes de tomar decisiones irreversibles.

Crear prototipos aislados para:

- [ ] Generador de chunks propio.
- [ ] BiomeSource y selección de biomas propia.
- [ ] Altura mínima y altura total alternativas.
- [ ] Lectura de límites verticales por iluminación, heightmaps, estructuras y colisiones.
- [ ] Render de cielo/espacio.
- [ ] Paquetes de sincronización de estado planetario.
- [ ] Recentrado de coordenadas sin perder al jugador.
- [ ] Cruce de borde de superficie en servidor dedicado.
- [ ] Guardado/recarga de regiones bajo una identidad lógica.
- [ ] Uso de memoria con varios sectores activos.
- [ ] Compatibilidad de render con Sodium e Iris cuando sea viable.

**Criterios de aceptación:**

- Cada prototipo tiene instrucciones reproducibles y resultados documentados.
- Las decisiones de arquitectura se basan en resultados, no en suposiciones.
- Se identifica qué modificaciones internas del motor son inevitables.
- El proyecto conserva una ruta viable de guardado y carga en un único mundo activo.

### Fase 3 — Modelo de datos del universo

**Objetivo:** representar todo el universo con datos antes de renderizarlo o generarlo.

- [ ] Crear Universe.
- [ ] Crear Galaxy.
- [ ] Crear StarSystem.
- [ ] Crear Star.
- [ ] Crear Planet.
- [ ] Crear Moon.
- [ ] Crear Orbit.
- [ ] Crear Sector y Region.
- [ ] Asignar identificadores estables e independientes del nombre visible.
- [ ] Crear jerarquía de pertenencia.
- [ ] Definir semillas deterministas.
- [ ] Definir coordenadas universales y coordenadas locales.
- [ ] Definir unidades y escalas.
- [ ] Definir catálogo consultable de cuerpos celestes.
- [ ] Definir estado de descubrimiento y exploración.
- [ ] Definir versión de datos y migraciones.
- [ ] Crear comandos de debug para consultar galaxia, sistema, planeta y coordenadas.

**Criterios de aceptación:**

- El servidor crea y consulta un universo de prueba.
- Cada cuerpo tiene identidad y semilla persistentes.
- Guardar y cargar conserva las relaciones.
- No se usan BlockPos gigantes como coordenadas astronómicas.

### Fase 4 — Sistema de coordenadas y origen flotante

**Objetivo:** permitir desplazamientos grandes sin usar coordenadas gigantes de Minecraft.

- [ ] Crear API de coordenadas universales.
- [ ] Crear API de coordenadas locales.
- [ ] Crear transformaciones entre ambos espacios.
- [ ] Crear OriginManager.
- [ ] Definir umbrales de recentrado.
- [ ] Recentrar sin cambiar la ubicación universal.
- [ ] Mantener posición, rotación, velocidad y estado de vuelo.
- [ ] Sincronizar la transformación con todos los clientes.
- [ ] Reposicionar de forma consistente entidades relevantes y naves.
- [ ] Controlar proyectiles, pasajeros y objetos en movimiento.
- [ ] Evitar rubberbanding, daño por caída y errores de colisión.
- [ ] Registrar telemetría de precisión y transformaciones.
- [ ] Crear pruebas de movimientos muy largos y repetidos.

**Criterios de aceptación:**

- El jugador puede avanzar una distancia universal grande sin salir del rango local controlado.
- Recentar no modifica la identidad ni la posición lógica.
- Las entidades cercanas se mantienen coherentes.
- Cliente y servidor concuerdan sobre el origen activo.

### Fase 5 — Topología de planetas y continuidad de superficie

**Objetivo:** permitir recorrer una superficie finita sin quedar bloqueado por sus bordes.

**Parte A: cuadrado con bordes conectados**

- [ ] Crear interfaz PlanetTopology.
- [ ] Definir tamaño, centro, límites y coordenadas normalizadas.
- [ ] Implementar conexión norte-sur.
- [ ] Implementar conexión este-oeste.
- [ ] Implementar cruce diagonal por esquinas.
- [ ] Mantener orientación, velocidad, montura y pasajeros.
- [ ] Cargar anticipadamente la región opuesta.
- [ ] Evitar duplicaciones de movimiento y bucles de cruce.
- [ ] Crear una superficie de prueba mínima.
- [ ] Visualizar uniones para depurar.
- [ ] Garantizar periodicidad del terreno y de los biomas.

**Parte B: topología de seis caras y cubo-esfera**

- [ ] Diseñar las seis caras cuadradas como parches identificables.
- [ ] Definir transformaciones entre caras.
- [ ] Resolver orientación de bloques, entidades y cámara al cruzar una arista.
- [ ] Resolver esquinas donde convergen tres caras.
- [ ] Diseñar continuidad de generación entre caras.
- [ ] Prototipar proyección a una superficie aproximadamente esférica.
- [ ] Evaluar gravedad radial y cámara respecto al centro del planeta.
- [ ] Comparar coste y calidad frente al modo plano.

**Criterios de aceptación:**

- En modo cuadrado, cruzar todos los bordes conserva continuidad y permite regresar al mismo punto lógico.
- No aparecen huecos ni saltos de terreno en las uniones.
- En modo de seis caras, los cruces mantienen orientación y colisiones.
- El modo elegido para el primer planeta jugable queda documentado.

### Fase 6 — Generación procedural planetaria

**Objetivo:** reemplazar la generación estándar del terreno de juego por una generación controlada por cada planeta.

- [ ] Crear PlanetGenerator.
- [ ] Crear perfiles de generación.
- [ ] Crear pipeline de terreno por etapas.
- [ ] Crear ruido determinista compatible con la topología.
- [ ] Crear relieve, llanuras, mesetas, montañas, costas y océanos.
- [ ] Crear distribución de biomas según clima y altura.
- [ ] Crear cuevas y cavidades.
- [ ] Crear minerales y recursos.
- [ ] Crear vegetación y características del terreno.
- [ ] Crear estructuras y puntos de interés.
- [ ] Crear reglas de generación por tipo de planeta.
- [ ] Separar semillas del universo, planeta, región y característica.
- [ ] Guardar versión del generador en datos del planeta.
- [ ] Añadir herramientas de visualización de altura y bioma.
- [ ] Probar bordes, esquinas y regeneración tras reinicio.
- [ ] Evitar bloquear el hilo principal durante tareas pesadas.

**Criterios de aceptación:**

- El terreno se genera con reglas propias del planeta.
- El mismo planeta produce resultados deterministas.
- No hay cortes en las uniones.
- Las regiones exploradas mantienen sus cambios.
- Existe al menos un planeta de pruebas totalmente explorable.

### Fase 7 — Persistencia, almacenamiento y streaming de terreno

**Objetivo:** conseguir que planetas distintos puedan compartir el espacio local sin compartir accidentalmente los mismos datos.

- [ ] Definir una clave persistente de chunk con universo, planeta, cara/sector y coordenadas locales.
- [ ] Diseñar almacenamiento por planeta/región.
- [ ] Crear gestor de regiones activas.
- [ ] Crear caché de chunks cercanos.
- [ ] Crear carga anticipada según dirección, velocidad y ruta.
- [ ] Descargar regiones de forma segura.
- [ ] Persistir modificaciones de bloques.
- [ ] Persistir block entities.
- [ ] Persistir entidades que deban sobrevivir a la descarga.
- [ ] Guardar estados de estructuras, contenedores y máquinas.
- [ ] Restaurar regiones sin duplicar entidades ni ticks.
- [ ] Añadir límites de memoria y colas de trabajo.
- [ ] Recuperarse de una región corrupta sin inutilizar todo el universo.
- [ ] Medir tiempos de lectura, escritura y materialización.
- [ ] Probar viajes repetidos entre varios planetas.

**Criterios de aceptación:**

- Dos planetas pueden reutilizar coordenadas locales sin sobrescribir datos.
- Los cambios permanecen al abandonar y volver.
- Las entidades no se duplican al recargar.
- La memoria se mantiene dentro del presupuesto definido.
- El streaming sucede sin cambio de dimensión.

### Fase 8 — Altura del mundo y capas espaciales

**Objetivo:** construir un rango vertical amplio para superficie, atmósfera, órbita y espacio dentro del mismo mundo activo.

- [ ] Definir altura mínima y máxima del espacio de juego.
- [ ] Definir margen de construcción de superficie.
- [ ] Definir capa atmosférica.
- [ ] Definir transición visual de atmósfera.
- [ ] Definir región orbital.
- [ ] Definir espacio cercano.
- [ ] Definir espacio profundo local.
- [ ] Crear altitud relativa a la superficie y al centro del planeta.
- [ ] Evitar lógica basada únicamente en Y absoluto.
- [ ] Adaptar generación a la altura elegida.
- [ ] Verificar heightmaps, iluminación, estructuras y colisiones.
- [ ] Verificar guardado y carga en alturas extremas.
- [ ] Sincronizar estado de capa con clientes.
- [ ] Crear pruebas de ascenso y descenso.

**Criterios de aceptación:**

- Se puede salir de la superficie y llegar a espacio sin cambio de dimensión.
- No hay techos invisibles inesperados.
- Iluminación, colisiones y guardado funcionan a las alturas definidas.
- La altura es configurable dentro de límites probados.

### Fase 9 — Gravedad, atmósfera y supervivencia planetaria

**Objetivo:** dar propiedades ambientales reales a cada planeta.

- [ ] Definir gravedad por planeta.
- [ ] Implementar gravedad efectiva según posición y altitud.
- [ ] Investigar gravedad radial para el modo cubo-esfera.
- [ ] Definir presión, densidad y resistencia atmosférica.
- [ ] Definir temperatura y clima.
- [ ] Definir oxígeno y atmósfera respirable.
- [ ] Crear protección mediante casco o traje.
- [ ] Crear reglas de exposición y daño.
- [ ] Crear flotación y movimiento en vacío.
- [ ] Sincronizar parámetros por región.
- [ ] Mantener simulación autoritativa en servidor.
- [ ] Probar multijugador en planetas con gravedades diferentes.
- [ ] Añadir opciones para desactivar daño ambiental en modo creativo.

**Criterios de aceptación:**

- Dos planetas pueden tener condiciones físicas distintas.
- La transición de gravedad no lanza al jugador ni rompe colisiones.
- El cliente no puede falsificar oxígeno, daño o gravedad.
- La física es estable en servidor dedicado.

### Fase 10 — Renderizado de cielo y objetos celestes

**Objetivo:** representar el universo sin cargar físicamente todos los planetas.

- [ ] Crear renderer de cielo.
- [ ] Crear campos de estrellas deterministas por galaxia.
- [ ] Crear representación de estrellas cercanas y lejanas.
- [ ] Crear modelos visuales de planetas y lunas distantes.
- [ ] Crear LOD por distancia aparente y tamaño en pantalla.
- [ ] Crear atmósfera visible desde superficie y órbita.
- [ ] Crear transición cielo diurno-atmósfera-espacio.
- [ ] Crear iluminación de estrellas cercanas.
- [ ] Representar anillos, lunas y cuerpos relevantes.
- [ ] Implementar culling.
- [ ] Separar la simulación del servidor del renderer de cliente.
- [ ] Sincronizar datos mínimos para render.
- [ ] Probar con renderizadores optimizados.
- [ ] Medir draw calls, memoria gráfica y FPS.

**Criterios de aceptación:**

- Un planeta lejano se ve sin cargar sus chunks.
- La distancia visual y el objeto lógico representan el mismo cuerpo celeste.
- El cielo no causa caídas graves de FPS.
- El render funciona en cliente limpio y en la matriz de compatibilidad seleccionada.

### Fase 11 — Generación de sistemas solares

**Objetivo:** crear sistemas con estrellas y múltiples cuerpos celestes.

- [ ] Crear generador de sistemas estelares.
- [ ] Crear clasificación de estrellas.
- [ ] Crear órbitas y distancias comprimidas.
- [ ] Crear planetas rocosos, oceánicos, desérticos, helados y gaseosos.
- [ ] Crear lunas.
- [ ] Crear anillos y cinturones de asteroides.
- [ ] Definir parámetros de temperatura e iluminación.
- [ ] Definir órbitas deterministas y estables.
- [ ] Crear nombres, identificadores y semillas.
- [ ] Crear generación bajo demanda para sistemas no visitados.
- [ ] Crear catálogo local de descubrimientos.
- [ ] Crear comandos de debug para listar cuerpos y órbitas.

**Criterios de aceptación:**

- Un sistema puede tener varios planetas y lunas reproducibles.
- Los cuerpos mantienen identidades estables.
- La generación de un sistema no crea chunks de todos sus planetas.
- Los planetas cercanos se muestran visualmente y se pueden seleccionar.

### Fase 12 — Nave, vuelo y física espacial

**Objetivo:** habilitar desplazamiento desde la superficie al espacio y vuelo entre cuerpos celestes.

- [ ] Crear vehículo/nave inicial de prueba.
- [ ] Crear control de despegue y aterrizaje.
- [ ] Crear movimiento de seis grados de libertad.
- [ ] Crear aceleración y desaceleración.
- [ ] Crear inercia y frenado.
- [ ] Crear control de cámara.
- [ ] Crear consumo de energía/combustible configurable.
- [ ] Crear estados de vuelo atmosférico y vacío.
- [ ] Crear piloto y pasajeros.
- [ ] Crear colisiones básicas y zonas de exclusión.
- [ ] Guardar estado de nave.
- [ ] Sincronizar física con el servidor.
- [ ] Evaluar librerías o frameworks de naves solo si tienen soporte exacto para la versión del proyecto.
- [ ] Mantener un adaptador propio para no acoplar todo el universo a un mod externo.

**Criterios de aceptación:**

- El jugador puede despegar, maniobrar y aterrizar.
- La nave funciona con latencia de servidor razonable.
- La nave y sus pasajeros sobreviven a guardados y recargas.
- El movimiento no depende de teletransportes entre dimensiones.

### Fase 13 — Navegación y selección de destinos

**Objetivo:** ofrecer una forma clara de localizar planetas, estrellas y rutas.

- [ ] Crear mapa del sistema solar.
- [ ] Crear mapa de galaxia.
- [ ] Crear catálogo de destinos descubiertos.
- [ ] Crear coordenadas y marcadores de navegación.
- [ ] Crear panel de datos de planeta.
- [ ] Mostrar atmósfera, gravedad, temperatura y recursos conocidos.
- [ ] Crear selección de destino.
- [ ] Crear estimación de ruta y duración de viaje de juego.
- [ ] Crear waypoints.
- [ ] Crear historial de destinos.
- [ ] Crear filtros para planetas explorados/no explorados.
- [ ] Crear sincronización segura del destino elegido.

**Criterios de aceptación:**

- El jugador puede seleccionar un planeta de su sistema.
- La información mostrada procede del modelo de datos real.
- Un destino no visitado puede seleccionarse sin generar chunks inmediatamente.

### Fase 14 — Viajes interplanetarios continuos

**Objetivo:** cerrar el ciclo completo entre la superficie de un planeta y otro planeta del mismo sistema, sin cambiar de dimensión.

- [ ] Crear estado de salida de planeta.
- [ ] Crear transición visual de ascenso a órbita.
- [ ] Crear modo de crucero espacial.
- [ ] Crear aceleración de viaje.
- [ ] Actualizar coordenadas universales durante el trayecto.
- [ ] Calcular aproximación al destino.
- [ ] Cargar anticipadamente datos y chunks del destino.
- [ ] Recentrar el origen local cuando sea necesario.
- [ ] Hacer que el planeta de origen se aleje visualmente.
- [ ] Hacer que el destino crezca y se vuelva navegable.
- [ ] Transicionar a órbita y atmósfera del destino.
- [ ] Permitir aterrizar y explorar.
- [ ] Conservar nave, pasajeros, inventario y estado del jugador.
- [ ] Recuperarse de desconexiones durante el viaje.
- [ ] Probar cancelación, colisión, desconexión y servidor detenido.

**Criterios de aceptación:**

- Se puede despegar de A, viajar a B y aterrizar en B.
- La dimensión activa no cambia en ningún punto.
- El jugador no ve una pantalla de carga obligatoria.
- El destino se materializa antes de que se necesite colisión/terreno.
- El viaje sobrevive a las condiciones de red y guardado probadas.

### Fase 15 — Galaxias y viajes interestelares

**Objetivo:** ampliar el universo a múltiples sistemas y galaxias.

- [ ] Crear coordenadas de galaxia y sistema.
- [ ] Crear generador determinista de galaxias.
- [ ] Crear distribución de estrellas.
- [ ] Crear tipos de galaxia y densidades.
- [ ] Crear regiones espaciales y sectores.
- [ ] Crear distancias comprimidas entre sistemas.
- [ ] Crear navegación interestelar.
- [ ] Crear viaje de crucero de larga distancia.
- [ ] Crear puntos de interés y anomalías.
- [ ] Crear descubrimiento y registro de sistemas.
- [ ] Crear datos procedurales bajo demanda.
- [ ] Crear visualización de galaxias desde el espacio.
- [ ] Crear reglas de semillas que eviten colisiones de identidad.
- [ ] Crear guardado parcial de datos visitados.

**Criterios de aceptación:**

- Una galaxia puede contener múltiples sistemas sin materializar sus planetas.
- Los sistemas se pueden descubrir y visitar.
- Los viajes no requieren dimensiones por galaxia.
- Un mismo ID siempre representa el mismo sistema.

### Fase 16 — Cubo-esfera y gravedad radial (expansión planetaria)

**Objetivo:** evolucionar de la superficie plana experimental a planetas físicamente redondeados, manteniendo regiones cuadradas como base de datos/generación.

- [ ] Finalizar el modelo de seis caras cuadradas.
- [ ] Definir transformaciones de cara a superficie.
- [ ] Implementar proyección de cubo a esfera.
- [ ] Crear coordenadas geográficas estables.
- [ ] Resolver chunks cerca de aristas y vértices.
- [ ] Resolver orientación de bloques y entidades.
- [ ] Implementar gravedad radial continua.
- [ ] Adaptar cámara, controles, salto y vuelo.
- [ ] Adaptar líquidos, iluminación y partículas.
- [ ] Adaptar mobs y pathfinding.
- [ ] Adaptar estructuras y generación.
- [ ] Crear un planeta de pruebas esférico completo.
- [ ] Comparar rendimiento con superficie plana.

**Criterios de aceptación:**

- El jugador puede rodear el planeta sin teletransporte de dimensión.
- La orientación cambia de forma continua y comprensible.
- La gravedad apunta hacia el centro de forma estable.
- La generación no tiene cortes entre caras.
- La versión esférica no rompe el modo de superficie cuadrada básico.

### Fase 17 — Vida, biomas y ecología alienígena

**Objetivo:** hacer que los planetas no sean solo terreno vacío.

- [ ] Crear perfiles de clima y ecosistema.
- [ ] Crear flora nativa.
- [ ] Crear fauna nativa.
- [ ] Crear reglas de spawn dependientes del planeta.
- [ ] Crear comportamiento de criaturas.
- [ ] Crear recursos y materiales exclusivos.
- [ ] Crear estructuras naturales y artificiales.
- [ ] Crear anomalías y puntos de interés.
- [ ] Crear reglas de supervivencia.
- [ ] Crear herramientas de exploración y escaneo.
- [ ] Crear registro de especies y descubrimientos.
- [ ] Crear límites de población por región.
- [ ] Evitar que la ecología de planetas descargados consuma ticks de forma excesiva.

**Criterios de aceptación:**

- Dos tipos de planeta se distinguen por ambiente y contenido.
- La fauna no se duplica al descargar/cargar regiones.
- Los sistemas de spawn respetan el estado del planeta.
- La simulación remota tiene un coste controlado.

### Fase 18 — Multijugador y autoridad del servidor

**Objetivo:** asegurar que el universo funciona correctamente con varios jugadores.

- [ ] El servidor decide la posición universal.
- [ ] El servidor decide el planeta y región actuales.
- [ ] El servidor valida el destino y el viaje.
- [ ] El servidor controla generación, persistencia y física crítica.
- [ ] Sincronizar estado de origen local.
- [ ] Sincronizar capas atmosféricas y planetarias.
- [ ] Sincronizar entidades, naves y pasajeros.
- [ ] Permitir jugadores en distintos planetas.
- [ ] Permitir jugadores en el mismo planeta y región.
- [ ] Manejar desconexiones durante transiciones.
- [ ] Manejar reinicios con jugadores en órbita o en viaje.
- [ ] Validar paquetes para evitar posiciones/destinos falsificados.
- [ ] Definir permisos administrativos y comandos.
- [ ] Probar con servidor dedicado real y varios clientes.

**Criterios de aceptación:**

- Dos jugadores pueden explorar planetas distintos simultáneamente.
- El servidor no depende de lógica crítica del cliente.
- Reconexión restaura ubicación y estado.
- No hay duplicación de jugadores, naves, inventarios o terreno.

### Fase 19 — Herramientas, configuración y administración

**Objetivo:** permitir configurar y diagnosticar el universo sin editar código.

- [ ] Crear configuración por mundo.
- [ ] Crear configuración por servidor.
- [ ] Crear opciones de generación.
- [ ] Crear opciones de escala y rendimiento.
- [ ] Crear comandos de administración.
- [ ] Crear comandos de diagnóstico.
- [ ] Crear herramienta para inspeccionar chunks y sectores.
- [ ] Crear herramienta para inspeccionar semillas y perfiles.
- [ ] Crear modo de generación de planeta de pruebas.
- [ ] Crear exportación/importación de datos de universo cuando sea seguro.
- [ ] Crear documentación de parámetros.
- [ ] Crear mensajes de error claros.

**Criterios de aceptación:**

- Los administradores pueden diagnosticar un planeta sin herramientas externas.
- Las opciones inválidas se rechazan con mensajes claros.
- La configuración no puede dejar el mundo en un estado irrecuperable.

### Fase 20 — Rendimiento, estabilidad y compatibilidad

**Objetivo:** preparar el mod para mundos de larga duración.

- [ ] Perfilar generación de terreno.
- [ ] Perfilar lectura/escritura de regiones.
- [ ] Perfilar recentrado.
- [ ] Perfilar render de cielo y planetas.
- [ ] Perfilar físicas de naves y jugadores.
- [ ] Perfilar simulación de fauna.
- [ ] Crear límites y cuotas de chunks.
- [ ] Crear límites de memoria y colas.
- [ ] Evitar operaciones pesadas en el hilo principal.
- [ ] Añadir pruebas de estrés.
- [ ] Probar mundos grandes y muchos planetas visitados.
- [ ] Probar reinicios abruptos y recuperación.
- [ ] Probar cliente dedicado, servidor dedicado y LAN.
- [ ] Crear matriz de compatibilidad con mods de rendimiento.
- [ ] Documentar incompatibilidades conocidas.
- [ ] Añadir métricas opcionales para depuración.

**Criterios de aceptación:**

- TPS, memoria y tiempos de carga cumplen los objetivos definidos en Fase 0.
- El servidor no carga todos los planetas a la vez.
- No hay pérdida de datos en las pruebas de recuperación.
- Las incompatibilidades conocidas están documentadas.

### Fase 21 — Pulido, release y mantenimiento

**Objetivo:** convertir el proyecto en una distribución estable.

- [ ] Revisar IDs, nombres y metadata.
- [ ] Revisar licencias de dependencias.
- [ ] Revisar configuración por defecto.
- [ ] Crear icono, descripción y capturas.
- [ ] Crear documentación de instalación.
- [ ] Crear guía de servidor dedicado.
- [ ] Crear guía de generación y exploración.
- [ ] Crear notas de versión.
- [ ] Verificar JAR final.
- [ ] Verificar SHA-256.
- [ ] Ejecutar CI completo.
- [ ] Probar instalación desde cero.
- [ ] Publicar release y adjuntar build.
- [ ] Etiquetar versión y actualizar changelog.
- [ ] Mantener migraciones de mundos entre versiones.

**Criterios de aceptación:**

- Build final descargable.
- CI aprobado.
- Instalación limpia verificada.
- Mundo de prueba abre, se explora, se guarda y vuelve a abrir.
- Las notas describen con precisión funciones implementadas y limitaciones.

---

## 5. Arquitectura de paquetes propuesta

La estructura definitiva se adaptará a la versión elegida, pero se recomienda mantener estas responsabilidades separadas:

- **core:** entrypoints, inicialización y ciclo de vida.
- **universe:** universo, galaxias, sistemas, estrellas e identidades.
- **coordinates:** coordenadas universales/locales, transformaciones y origen flotante.
- **planet:** modelos de planeta, topologías, biomas y perfiles.
- **worldgen:** generadores, ruido, terreno, cuevas y estructuras.
- **storage:** persistencia por planeta, regiones, caché y recuperación.
- **space:** capas espaciales, sectores, órbitas y viajes.
- **physics:** gravedad, atmósfera, movimiento y colisiones.
- **vehicles:** naves, pilotos, pasajeros y control.
- **network:** payloads, sincronización y validación.
- **client/render:** cielo, planetas distantes, LOD, cámara y efectos.
- **client/ui:** mapas, navegación y pantallas.
- **entity:** fauna, entidades de espacio y objetos de interés.
- **compat:** adaptadores opcionales para APIs o mods externos.
- **command:** comandos de jugador y administración.
- **config:** parámetros y validación.

El código de generación, persistencia y simulación no debe depender de clases de renderizado del cliente.

---

## 6. Riesgos técnicos que deben tratarse como trabajo de primera clase

| Riesgo | Por qué importa | Mitigación |
|---|---|---|
| Altura personalizada | Muchos sistemas del motor consultan los límites verticales | Prototipo temprano y pruebas de todos los sistemas afectados |
| Bordes conectados | No basta con mover al jugador; terreno y datos deben coincidir | Topología explícita y generación periódica |
| Gravedad radial | El movimiento vanilla asume gravedad vertical en muchas rutas | Implementación incremental y adaptadores bien aislados |
| Chunks de planetas | Las claves normales no distinguen planetas que reutilizan coordenadas locales | Almacenamiento por identidad universal |
| Coordenadas grandes | Precisión y chunks se degradan | Coordenadas lógicas y origen flotante |
| Streaming | El terreno debe estar listo antes de que el jugador llegue | Carga anticipada, colas y presupuestos |
| Rendering lejano | No se pueden cargar todos los planetas como chunks | LOD y modelos de cielo |
| Multijugador | Cliente y servidor deben acordar posición y universo | Autoridad del servidor y paquetes versionados |
| Compatibilidad con mods | Mixins y cambios de motor pueden interferir con otros mods | Pocos Mixins, pruebas y compat opcional |
| Persistencia | Una corrupción puede arruinar cientos de horas de exploración | Versionado, copias seguras y pruebas de recuperación |

---

## 7. Reglas obligatorias de desarrollo

1. Trabajar una fase por vez; no saltar a la siguiente para aparentar progreso.
2. Antes de programar, revisar los archivos reales del repositorio y la versión exacta de las APIs.
3. No inventar métodos, eventos, clases ni firmas de Minecraft/Fabric.
4. Consultar documentación y código fuente de la versión elegida cuando una API no esté clara.
5. Separar lógica de servidor, cliente y renderizado.
6. Usar Mixins solo cuando una API pública no sea suficiente; documentar por qué se necesita cada uno.
7. No añadir dependencias incompatibles con la versión del proyecto.
8. No declarar una función terminada porque compila: entrar al juego y probarla.
9. Para cada fase, entregar archivos cambiados, explicación técnica y pasos de prueba.
10. Mantener este ROADMAP.md actualizado con casillas completadas solo después de verificar los criterios.
11. Cada fase terminada debe tener CI aprobado y un JAR descargable.
12. Si una fase falla, corregir la causa concreta antes de aumentar el alcance.
13. Guardar decisiones de arquitectura importantes en documentos ADR.
14. No borrar ni migrar datos de mundos sin un plan probado de recuperación.
15. Toda operación del universo que afecte a varios jugadores debe validarse en servidor dedicado.

### Plantilla para cerrar una fase

- **Fase:** número y nombre.
- **Cambios:** archivos nuevos/modificados y responsabilidad de cada uno.
- **Build:** resultado y enlace al JAR.
- **CI:** enlace/resultado de la ejecución.
- **Pruebas:** pasos ejecutados y resultados observados.
- **Limitaciones:** problemas conocidos que siguen abiertos.
- **Roadmap:** casillas actualizadas únicamente si todos los criterios se cumplen.

---

## 8. Referencias técnicas iniciales

Estas referencias son puntos de partida para investigar; no sustituyen la verificación de compatibilidad con la versión exacta del proyecto.

- Fabric para Minecraft 26.4: https://fabricmc.net/2026/12/08/264.html
- Fabric API: https://modrinth.com/mod/fabric-api
- Cardinal Components API: https://modrinth.com/mod/cardinal-components-api
- Valkyrien Skies: https://modrinth.com/mod/valkyrien-skies/
- GravityChanger (referencia de gravedad por ejes): https://github.com/Fusion-Flux/Gravity-Api
- CubicChunks: https://modrinth.com/project/cubicchunks

**Revisión de compatibilidad inicial:** 21 de diciembre de 2026. Volver a consultar versiones, licencias, mantenimiento y APIs antes de añadir cualquier dependencia.

---

## 9. Definición de éxito del proyecto

No Cube's Sky podrá considerarse una primera versión jugable cuando un jugador pueda:

1. Crear/abrir un universo.
2. Aparecer en un planeta generado por el sistema propio.
3. Recorrer su superficie y cruzar los límites de forma continua.
4. Explorar y modificar terreno que persista al salir.
5. Ascender hasta el espacio dentro del mismo mundo activo.
6. Ver otros cuerpos celestes sin que sus chunks estén cargados.
7. Pilotar una nave y viajar a otro planeta.
8. Llegar, aterrizar y explorar el nuevo planeta sin cambiar de dimensión.
9. Volver a viajar y recuperar correctamente el estado de ambos planetas.
10. Repetir el flujo en un servidor dedicado y con más de un jugador.

Las galaxias, la vida alienígena, las naves avanzadas y los planetas esféricos son expansiones del universo, pero la base de coordenadas, almacenamiento, generación, streaming y viaje debe diseñarse desde el principio para soportarlos.

**La prioridad no es crear mil planetas de inmediato. La prioridad es conseguir que dos planetas funcionen correctamente dentro de un mismo mundo.**