# No Cube's Sky — Roadmap maestro

> **Visión:** transformar Minecraft Java en la base de un universo voxel explorable formado por planetas completamente planos, cuadrados y finitos, con bordes conectados, generación procedural propia, atmósferas y órbitas, sistemas solares y galaxias. El jugador viajará entre todos esos lugares sin cambiar de dimensión durante el viaje.

**Estado inicial:** el repositorio comenzó vacío.  
**Estado actual del proyecto:** la base Fabric para Minecraft 1.20.1 incluye worldgen periódico de planetas cuadrados, modelo de universo, coordenadas y descubrimientos, snapshots NBT con journal write-ahead, recuperación, auditoría, reconciliación, preparación DataFixer, planes durables de restauración, preflight integral de source/prepared/backup y validación NBT nativa de Minecraft para la vista previa de recuperación (0.39.0). La deserialización/aplicación en chunks vivos, POI, entidades y remapeo físico todavía no está implementada.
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

### 2.1 Planetas planos y bordes conectados

**Decisión de diseño:** todos los planetas y lunas explorables serán superficies completamente planas, cuadradas y finitas. No habrá curvatura, polos, caras laterales ni gravedad radial.

Para conservar la idea de poder recorrer el mundo indefinidamente, los cuatro bordes estarán conectados:

- Al cruzar el borde norte, el jugador reaparece por el borde sur.
- Al cruzar el borde sur, reaparece por el norte.
- Al cruzar el borde este, reaparece por el oeste.
- Al cruzar el borde oeste, reaparece por el este.
- Los cruces diagonales y las esquinas deben resolverse de manera determinista.
- El jugador conserva orientación, velocidad, montura, pasajeros y estado.

Esta superficie es matemáticamente periódica (topología de toro), pero visual y físicamente es plana. **No es una esfera ni pretende simular un globo.** La generación del terreno y los biomas debe repetirse sin cortes en los bordes.

El espacio se alcanza ascendiendo verticalmente desde cualquier punto de la superficie. No se despega por un borde físico del planeta, porque sus bordes están conectados entre sí.

Quedan fuera del diseño: cubo-esferas, planetas redondos, seis caras conectadas, orientación gravitatoria por superficie y gravedad radial. No se dedicarán fases a implementarlos.

La arquitectura mantendrá separada la identidad del planeta de sus coordenadas locales para permitir que todos los planetas compartan el mismo espacio activo de Minecraft sin compartir accidentalmente sus datos.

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

Cada planeta tendrá una definición determinista con semilla, tamaño cuadrado, reglas de periodicidad, terreno, biomas, clima, recursos, estructuras, atmósfera y versión del generador. Los algoritmos de ruido y distribución tendrán que producir resultados compatibles en los bordes opuestos para que el wrap-around no genere costuras.

### 2.5 Altura vertical

La altura de Minecraft no equivale a la distancia universal. El mundo tendrá un rango vertical configurable y probado. La atmósfera, la órbita y el espacio profundo se modelarán como regiones lógicas y jugables dentro del mismo mundo activo.

No se prometerá altura infinita. Se buscará un rango amplio y viable, sin romper iluminación, guardado, generación, colisiones ni compatibilidad.

---

## 3. Stack técnico elegido y política de dependencias

**Decisión de versión:** No Cube's Sky se desarrollará para **Minecraft Java 1.20.1 + Fabric + Java 17**. Se descarta 26.4 como versión objetivo del proyecto. La elección de 1.20.1 responde a la disponibilidad y madurez de APIs y mods importantes para experimentar con física de naves y sistemas espaciales.

El repositorio comenzó vacío y todavía no contiene código ni configuración de build. Esta es la decisión técnica de partida; los números exactos de Loader, Loom y Gradle se fijarán al crear la plantilla y se comprobarán mediante una build limpia.

| Elemento | Decisión |
|---|---|
| Minecraft Java | **1.20.1** |
| Loader | **Fabric** |
| Java | **17** |
| Fabric API | **0.92.13+1.20.1** como versión inicial verificada; actualizar solo con pruebas |
| Fabric Loader | Última versión estable compatible con Minecraft 1.20.1, fijada en Gradle |
| Fabric Loom | Versión estable compatible con 1.20.1 y Java 17 |
| Gradle | Wrapper compatible con la versión elegida de Loom |
| Mappings | Yarn para 1.20.1, con versión exacta fijada |
| Lenguaje | Java |

### ¿Por qué Fabric y no Forge?

Valkyrien Skies 2 y Eureka! Ships publican compatibilidad con 1.20.1 tanto para Fabric como para Forge. Fabric también dispone de Gravity API para 1.20.1 y Cardinal Components API, y es una ruta de desarrollo coherente con los proyectos Fabric anteriores del autor. No necesitamos Create como dependencia del núcleo del universo.

Forge 1.20.1 tiene una oferta más amplia en algunas áreas —por ejemplo, Create 6 para 1.20.1 se distribuye para Forge/NeoForge—, pero esa ventaja no justifica cambiar de loader en esta etapa porque las integraciones clave para el prototipo espacial también existen en Fabric. Si una dependencia crítica futura solo existe para Forge, se evaluará con un prototipo y una decisión ADR; no se cambiará el loader de forma improvisada.

### 3.1 APIs y librerías que se deben evaluar

La regla será aprovechar APIs existentes antes de escribir sistemas duplicados. Ninguna librería de terceros será requisito del núcleo hasta demostrar que resuelve una necesidad concreta y que no compromete la persistencia, la generación o el servidor dedicado.

| Tecnología | Posible uso | Decisión inicial |
|---|---|---|
| Fabric API | Eventos, networking, registro, hooks e integración con Minecraft | Base del proyecto |
| Minecraft vanilla APIs | Generación de chunks, registries, guardado, entidades, datos y paquetes | Preferirlas cuando sean suficientes |
| Mixins | Intervenir en partes internas del motor que no tengan hook público | Solo imprescindibles, documentados y probados |
| Cardinal Components API | Datos persistentes/sincronizados adjuntos a jugadores, mundos u objetos | Candidata opcional para Fabric 1.20.1; comparar primero con datos vanilla |
| Fabric Rendering API | Cielo, estrellas, planetas distantes y efectos de cliente | Investigar primero |
| JOML y utilidades incluidas por Minecraft | Vectores, matrices y transformaciones | Reutilizar las dependencias existentes |
| Bibliotecas de configuración | Configuración de cliente/servidor | Elegir solo si ahorran código real |
| Bibliotecas de animación | Naves, fauna y entidades | Evaluar cuando existan modelos reales |
| Sodium / Iris | Compatibilidad de renderizado optimizado y shaders | Solo matriz de pruebas; nunca requisito para jugar |
| Herramientas de profiling | Medir ticks, memoria, generación y renderizado | Usar durante desarrollo y CI |

### 3.2 Mods y APIs existentes: compatibilidad y límites reales

Estas herramientas son candidatas para acelerar partes concretas. **No hacen por sí solas un universo continuo ni reemplazan el trabajo del motor propio.**

| Proyecto | Compatibilidad relevante | Cómo lo usaremos |
|---|---|---|
| **Valkyrien Skies 2** | Su documentación identifica 1.20.1 como versión principal y publica soporte Fabric y Forge | Estudiar e integrar detrás de un adaptador para prototipos de física de naves. No será dueño de las coordenadas universales, el streaming ni el guardado planetario |
| **Eureka! Ships!** | Tiene releases 1.20.1 para Fabric y Forge; es un addon de VS2 y su propia ficha advierte que sigue en alpha | Referencia/prototipo opcional de nave construida con bloques. No será dependencia obligatoria ni base de la navegación entre galaxias |
| **Gravity API / GravityChanger** | La API Fabric declara compatibilidad 1.20–1.20.1 | No es necesaria para el diseño principal, porque todos los planetas usan gravedad vertical. Solo se evaluará para mecánicas opcionales y aisladas |
| **Cardinal Components API** | Tiene publicación Fabric para 1.20–1.20.1 | Candidata para datos adjuntos y sincronizados; no usarla para reemplazar el formato de guardado universal |
| **TerraBlender** | Disponible para Fabric y Forge en la familia 1.20.x | Útil si necesitamos registrar/mezclar biomas. No reemplaza nuestro PlanetChunkGenerator ni resuelve topología, caras o bordes |
| **Terralith** | Datapack/mod de worldgen con soporte 1.20.1 | Referencia de diseño o recurso de pruebas, no generador base: el terreno del universo debe ser propio |
| **Create** | Create 6 para 1.20.1 se distribuye para Forge/NeoForge, no como base Fabric | No es necesario para el núcleo. Solo reabrir la decisión de loader si aparece una integración imprescindible |

**CubicChunks:** se conserva como referencia histórica para investigar límites verticales y secciones de chunks. No se considera una dependencia compatible con nuestro stack 1.20.1 Fabric hasta encontrar y probar un release que lo demuestre.

**Regla de integración:** todas las dependencias opcionales deben aislarse tras interfaces/adaptadores en `compat/`. El núcleo debe arrancar y conservar un mundo funcional sin Valkyrien Skies, Eureka, Gravity API, Cardinal Components o TerraBlender instalados.

### 3.3 Política de dependencias

- [ ] Preferir API oficial de Minecraft/Fabric antes de añadir otra librería.
- [ ] Mantener opcionales las integraciones con mods de terceros.
- [ ] No distribuir bibliotecas sin comprobar sus licencias.
- [ ] Fijar versiones reproducibles; evitar rangos flotantes.
- [ ] Probar dependencias tanto en cliente como en servidor dedicado.
- [ ] Aislar integraciones tras interfaces/adaptadores.
- [ ] Documentar qué funcionalidades se desactivan si una integración opcional no está instalada.
- [ ] No copiar código de otros proyectos sin revisar licencia y atribución.
- [ ] No sacrificar estabilidad del mundo por incorporar una API experimental.
- [ ] No forzar JARs compilados para otra versión o loader.
- [ ] Mantener una matriz de compatibilidad con versión exacta, loader, dependencias y resultado de prueba.

---

## 4. Roadmap por fases

### Fase 0 — Especificación y decisiones técnicas

**Objetivo:** cerrar las decisiones que condicionan toda la arquitectura.

- [x] Fijar Minecraft Java 1.20.1 como versión objetivo.
- [x] Fijar Fabric como loader.
- [x] Fijar Java 17.
- [ ] Crear la plantilla con versiones exactas de Fabric Loader, Loom, Gradle y Yarn, y comprobar una build limpia.
- [ ] Definir si el universo se alojará en el Overworld o en una única dimensión propia.
- [ ] Confirmar que nunca habrá cambio de dimensión al viajar entre planetas.
- [x] Fijar planetas y lunas como superficies planas y cuadradas.
- [x] Fijar wrap-around en los cuatro bordes, manteniendo la superficie periódica.
- [x] Descartar cubo-esferas, caras conectadas y gravedad radial del alcance del proyecto.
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
- Minecraft 1.20.1, Fabric y Java 17 quedan fijados; Loader, Loom, Gradle y Yarn tienen versiones exactas fijadas en los archivos del proyecto.
- La superficie plana cuadrada y el wrap-around están definidos explícitamente.
- Se conoce qué puntos necesitan API pública y cuáles pueden requerir Mixin.
- No se inicia una reescritura masiva sin prototipos de viabilidad.

### Fase 1 — Estructura base, build y CI

**Objetivo:** tener un mod instalable y una cadena de compilación reproducible.

**Progreso de implementación:** versión `0.1.0` construida correctamente en CI run #4 (`50882478896`). `./gradlew build`, pruebas unitarias, validación de metadata, verificación del JAR y publicación del artifact finalizaron correctamente. SHA-256 del JAR: `ef8b3422bd90c8abb6966eb197d5fde1b5f2e84a6b683f1d2e6adaa5bf6b202b`. Las pruebas de arranque dentro del cliente y del servidor dedicado siguen pendientes; por eso la fase aún no se declara totalmente cerrada.

- [x] Crear proyecto Fabric para Minecraft 1.20.1.
- [x] Configurar Gradle 8.7, Loom 1.6.12 y repositorios.
- [x] Crear entrypoints común, cliente y servidor dedicado.
- [x] Registrar metadata, nombre, licencia, entrypoints y dependencias.
- [x] Crear estructura inicial de paquetes y separar código común del cliente.
- [x] Añadir GitHub Actions para compilar y probar en push, pull request y ejecución manual.
- [x] Publicar JAR de CI como artifact (`no-cubes-sky-0.1.0`; CI run #4 aprobado).
- [x] Añadir verificación de metadata y formato SemVer.
- [x] Añadir pruebas unitarias del parser/ordenador MAJOR.MINOR.PATCH.
- [x] Documentar build, instalación, smoke test y política de versionado.

**Criterios de aceptación:**

- Arranca cliente limpio.
- Arranca servidor dedicado limpio.
- El mod se identifica correctamente.
- CI está aprobado.
- Existe un JAR descargable y se verifica su SHA-256.

### Fase 2 — Laboratorio de compatibilidad y prototipos críticos

**Objetivo:** comprobar los límites reales del motor antes de tomar decisiones irreversibles.

**Progreso de prototipos (`0.2.0`–`0.5.0`):**

- `0.2.0`: sesión temporal de límites cuadrados y cruce de bordes en servidor.
- `0.3.0`: sampler determinista de altura con ruido periódico en ambos ejes y materializador de una superficie de 256×256 bloques en el Overworld.
- `0.4.0`–`0.4.1`: campos periódicos de temperatura y humedad; seis perfiles de superficie con paletas propias y pruebas de igualdad matemática en los bordes.
- `0.5.0`: `PeriodicPlanetBiomeSource` registrado y `SquarePlanetChunkGenerator` registrado mediante codecs nativos; preset seleccionable **No Cube's Sky: Square Planet**; los chunks nuevos se generan directamente con la altura y paleta climática periódicas.
- Comandos: `/ncs info`, `/ncs worldgen`, `/ncs planet test`, `generate`, `biome`, `edge`, `status` y `exit`.

**Límites de alcance:** la nueva BiomeSource mapea los seis perfiles a entradas de biomas vanilla, no registra seis biomas nuevos. El preset usa un período de 256 bloques y semilla de prototipo fija; el rango vertical es -64..319. Las cuevas están desactivadas. La generación nativa no implementa todavía teleportación automática al cruzar los bordes, guardado por identidad de planeta, streaming, estructuras propias ni viaje espacial. El antiguo materializador temporal sigue siendo una herramienta separada. **La Fase 2 permanece abierta** hasta comprobar visualmente el preset, la repetición de terreno, los bordes, la persistencia y un servidor dedicado.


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

**Progreso de implementación (0.6.0–0.9.0):** existe un modelo inmutable Universe/Galaxy/StarSystem/Star/Planet/Moon/Orbit/Sector/Region, UUID deterministas, persistencia NBT y enlace de semilla al generador nativo. `0.8.0` añade posiciones universales en años luz, órbitas en AU, conversión de coordenadas locales y direccionamiento sector/región. `0.9.0` añade progreso independiente por jugador/universo: el servidor registra el primer contacto con el planeta y cada nueva región registrada visitada, conservando la marca temporal de primer descubrimiento. `/ncs universe discoveries` consulta el diario. El guardado/recarga y servidor dedicado aún requieren prueba manual.

- [x] Crear Universe.
- [x] Crear Galaxy.
- [x] Crear StarSystem.
- [x] Crear Star.
- [x] Crear Planet.
- [x] Crear Moon.
- [x] Crear Orbit.
- [x] Crear Sector y Region.
- [x] Asignar identificadores estables e independientes del nombre visible.
- [x] Crear jerarquía de pertenencia.
- [x] Definir semillas deterministas.
- [x] Definir coordenadas universales (años luz) y coordenadas locales de superficie (bloques X/Z periódicos y Y vertical).
- [x] Definir unidades y escalas: 1 bloque por unidad de superficie; posiciones astronómicas en ly; semi-eje orbital en AU.
- [x] Definir catálogo consultable de cuerpos celestes y listarlo por jerarquía.
- [x] Definir estado de descubrimiento y exploración persistente por jugador y universo.
- [x] Definir versión/schema de datos persistentes.
- [x] Implementar migración de catálogo data-version 1 a 2 y esquema 1 a 2.
- [x] Implementar migración de catálogo data-version 1/2 a 3 y esquema espacial 3.
- [x] Vincular la semilla guardada del planeta principal con la semilla efectiva configurada en el generador nativo.
- [x] Crear comandos de debug para consultar galaxia, sistema, planeta y coordenadas (`/ncs universe catalog`, `/ncs universe coordinates`).

**Criterios de aceptación:**

- El servidor crea y consulta un universo de prueba.
- Cada cuerpo tiene identidad y semilla persistentes.
- Guardar y cargar conserva las relaciones.
- No se usan BlockPos gigantes como coordenadas astronómicas.
- El progreso de descubrimiento pertenece al jugador y al universo correctos, y sobrevive al guardado/recarga.

### Fase 4 — Sistema de coordenadas y origen flotante

**Objetivo:** permitir desplazamientos grandes sin usar coordenadas gigantes de Minecraft.

- [x] Crear API de coordenadas universales (UniversePosition).
- [x] Crear API de coordenadas locales continuas en unidades de bloque (LocalSpacePosition).
- [x] Crear transformaciones bidireccionales entre ambos espacios (CoordinateTransform).
- [x] Crear OriginManager para planificar y aplicar cambios de marco local.
- [x] Definir umbrales de recentrado y alineación a cuadrícula.
- [x] Implementar cálculo y aplicación matemática de un marco recentrado preservando la ubicación universal lógica.
- [x] Persistir el marco lógico inicial y su telemetría de previsualizaciones en el Overworld por UUID de universo.
- [ ] Aplicar el recentrado al mundo Minecraft sin alterar la ubicación universal.
- [ ] Mantener posición, rotación, velocidad y estado de vuelo.
- [ ] Sincronizar la transformación con todos los clientes.
- [ ] Reposicionar de forma consistente entidades relevantes y naves.
- [ ] Controlar proyectiles, pasajeros y objetos en movimiento.
- [ ] Evitar rubberbanding, daño por caída y errores de colisión.
- [x] Registrar telemetría persistente de precisión y previsualizaciones de transformaciones.
- [ ] Registrar telemetría de transformaciones reales aplicadas al mundo y su sincronización.
- [x] Crear pruebas unitarias de transformaciones a larga distancia, umbrales, alineación, preservación universal y planes de recentrado repetidos.
- [x] Definir snapshots inmutables de participantes con posición, rotación, velocidad, caída/vuelo, sprint y relaciones vehículo/pasajeros.
- [x] Preparar un lote transaccional que traslada las posiciones de todos los participantes capturados sin alterar el resto de su estado.
- [x] Validar que el grafo de vehículos/pasajeros esté completo, sea recíproco y no contenga ciclos.
- [x] Revalidar marco, identidades y estado completo de todos los participantes inmediatamente antes de un futuro commit.
- [x] Crear pruebas unitarias de preservación de estado y rechazo de transacciones obsoletas.
- [x] Capturar desde el hilo del servidor las entidades actualmente registradas en el Overworld.
- [x] Construir snapshots en vivo de posición, rotación, velocidad, caída/vuelo, sprint y relaciones vehículo/pasajeros.
- [x] Validar el grafo de entidades montadas contra el conjunto capturado del ServerWorld.
- [x] Exponer `/ncs origin capture` como preflight de solo lectura y preparar un lote real si el jugador supera el umbral.
- [ ] Capturar entidades guardadas en chunks descargados y block entities.
- [ ] Crear pruebas de movimientos muy largos y repetidos dentro de Minecraft con el recentrado real activo.

**Implementaciones 0.12.0–0.13.0:** el modelo prepara lotes inmutables y rechaza planes obsoletos; `/ncs origin capture` obtiene snapshots de las entidades activas registradas en el Overworld desde el hilo del servidor. El preflight sigue siendo de solo lectura: no aplica el desplazamiento, no incluye entidades de chunks descargados o block entities, no reubica chunks/bloques y no sincroniza clientes.

**Criterios de aceptación:**

- El jugador puede avanzar una distancia universal grande sin salir del rango local controlado.
- Recentar no modifica la identidad ni la posición lógica.
- Las entidades cercanas se mantienen coherentes.
- Cliente y servidor concuerdan sobre el origen activo.

### Fase 5 — Planetas planos y continuidad de bordes

**Objetivo:** implementar una superficie cuadrada, finita y completamente plana cuyos cuatro bordes estén conectados entre sí.

- [ ] Crear interfaz PlanetBoundarySystem para normalizar coordenadas de superficie.
- [ ] Definir tamaño, centro, límites y coordenadas locales del planeta.
- [ ] Implementar wrap-around norte-sur.
- [ ] Implementar wrap-around este-oeste.
- [ ] Resolver cruces diagonales y esquinas en un único paso determinista.
- [ ] Mantener orientación, velocidad, montura, pasajeros y estado de vuelo.
- [ ] Cargar anticipadamente los chunks del borde opuesto.
- [ ] Evitar loops de teletransporte, rubberbanding y doble procesamiento en un tick.
- [ ] Mantener la identidad lógica del jugador y las entidades durante el cruce.
- [ ] Crear una superficie cuadrada de prueba con tamaño configurable.
- [ ] Crear visualización/debug de límites y coordenadas normalizadas.
- [ ] Garantizar que terreno, ruido, biomas, líquidos y estructuras sean periódicos.
- [ ] Diseñar una estrategia para estructuras que atraviesen una unión.
- [ ] Probar múltiples jugadores cruzando bordes simultáneamente.
- [ ] Probar reconexión del jugador cerca de un borde.
- [ ] Probar las cuatro esquinas y el cruce diagonal a máxima velocidad.

**Criterios de aceptación:**

- Cruzar cualquier borde lleva al borde opuesto del mismo planeta sin cambiar de dimensión.
- Los cruces conservan posición lógica, velocidad, orientación, montura y pasajeros.
- No aparecen costuras de terreno o biomas en ninguna unión.
- Dos jugadores que cruzan el mismo borde mantienen posiciones consistentes.
- El sistema funciona en servidor dedicado y sobrevive a guardar/cargar.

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

### Fase 9 — Gravedad vertical, atmósfera y supervivencia planetaria

**Objetivo:** dar propiedades ambientales distintas a cada planeta sin introducir gravedad radial ni cambiar la orientación del jugador.

- [ ] Mantener la gravedad dirigida verticalmente hacia abajo (-Y), como en Minecraft.
- [ ] Usar la gravedad vanilla como valor inicial del proyecto.
- [ ] Investigar un multiplicador vertical por planeta solo como mejora opcional y aislada.
- [ ] Definir presión, densidad y resistencia atmosférica.
- [ ] Definir temperatura y clima.
- [ ] Definir oxígeno y atmósfera respirable.
- [ ] Crear protección mediante casco o traje.
- [ ] Crear reglas de exposición y daño.
- [ ] Crear flotación y movimiento en vacío al abandonar la atmósfera.
- [ ] Sincronizar parámetros ambientales por planeta/región.
- [ ] Mantener simulación autoritativa en servidor.
- [ ] Probar multijugador en planetas con atmósferas y condiciones distintas.
- [ ] Añadir opciones para desactivar daño ambiental en modo creativo.

**Criterios de aceptación:**

- La orientación gravitatoria siempre es vertical; no hay gravedad radial.
- Los planetas pueden tener condiciones atmosféricas distintas.
- El cliente no puede falsificar oxígeno ni daño ambiental.
- La física es estable en servidor dedicado y conserva el comportamiento vanilla cuando la función opcional está desactivada.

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

### Fase 16 — Infraestructura orbital y estaciones espaciales

**Objetivo:** ampliar la exploración espacial con construcciones persistentes que no dependan de la geometría de los planetas.

- [ ] Crear estaciones orbitales modulares.
- [ ] Crear satélites artificiales y balizas de navegación.
- [ ] Crear restos de naves y puntos de interés espaciales.
- [ ] Crear módulos habitables y zonas presurizadas.
- [ ] Crear sistemas básicos de energía y soporte vital.
- [ ] Crear puntos de atraque para naves.
- [ ] Crear almacenamiento persistente de estaciones y estructuras.
- [ ] Definir órbitas lógicas alrededor de planetas planos.
- [ ] Mantener las estaciones fuera del terreno planetario y dentro del mismo mundo activo.
- [ ] Crear herramientas administrativas para colocar y reparar estaciones.
- [ ] Sincronizar las estructuras con jugadores cercanos.

**Criterios de aceptación:**

- Una estación puede permanecer en órbita lógica de un planeta.
- Sus bloques, inventarios y módulos sobreviven a reinicios.
- Los jugadores pueden llegar, atracar y salir sin cambiar de dimensión.
- Las estaciones lejanas se representan sin mantener todos sus chunks cargados.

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
| Bordes conectados | El terreno, las entidades y los datos deben coincidir al cruzar los límites | Coordenadas periódicas, pre-carga del borde opuesto y pruebas de esquinas |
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

Referencias verificadas para la decisión de stack del **21 de diciembre de 2026**. Antes de añadir una dependencia, se debe revisar su changelog, licencia, loader y versión exacta.

- Fabric API 0.92.13+1.20.1: https://modrinth.com/mod/fabric-api/version/0.92.13%2B1.20.1
- Cardinal Components API 5.x (Fabric 1.20–1.20.1): https://modrinth.com/mod/cardinal-components-api
- Valkyrien Skies — FAQ y versión principal 1.20.1: https://valkyrienskies.org/wiki/FAQ
- Valkyrien Skies — lista de mods/addons y loaders soportados: https://valkyrienskies.org/mods
- Eureka! Ships! — releases para Fabric y Forge 1.20.1; revisar aviso alpha: https://modrinth.com/mod/eureka/
- Gravity API — Fabric/Quilt 1.20–1.20.1: https://modrinth.com/project/gravity-api
- Código y documentación de Gravity API para la rama 1.20.1: https://github.com/Fusion-Flux/Gravity-Api/tree/1.20.1
- TerraBlender — biblioteca de integración de biomas: https://modrinth.com/mod/TerraBlender
- Terralith — worldgen de referencia: https://modrinth.com/datapack/terralith
- Create — compatibilidad de 1.20.1 Forge/NeoForge: https://modrinth.com/mod/create/
- CubicChunks — referencia para investigar, no dependencia aprobada: https://modrinth.com/project/cubicchunks

**Aclaración sobre gravedad:** No Cube's Sky no necesita gravedad radial ni rotación de orientación según la superficie. Todos los planetas son planos y usan gravedad vertical. Gravity API no es necesaria para el objetivo principal; solo podrá evaluarse en el futuro para mecánicas opcionales que no alteren la arquitectura base.

**Aclaración sobre worldgen:** bibliotecas como TerraBlender ayudan con la integración de biomas, pero no sustituyen el generador planetario, el sistema de caras cuadradas, el almacenamiento por planeta o el streaming universal.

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

Las galaxias, la vida alienígena, las naves avanzadas y las estaciones orbitales son expansiones del universo. Todos los planetas y lunas seguirán siendo superficies planas y cuadradas; la base de coordenadas, almacenamiento, generación periódica, streaming y viaje debe diseñarse desde el principio para soportarlos.

**La prioridad no es crear mil planetas de inmediato. La prioridad es conseguir que dos planetas funcionen correctamente dentro de un mismo mundo.**

### Fase 4 — Origen flotante y almacenamiento planetario: incremento 0.14.0

- [x] Definir identidad lógica de chunk como (UUID de universo, UUID de planeta, chunk X/Z lógico).
- [x] Separar la dirección lógica del chunk de su slot temporal en coordenadas Minecraft.
- [x] Añadir un índice bidireccional thread-safe que rechaza colisiones de slots.
- [x] Proteger contra callbacks de descarga obsoletos mediante validación del slot esperado.
- [x] Añadir reemplazo completo prevalidado y atómico del mapa, con revisión monotónica.
- [x] Añadir pruebas unitarias de aislamiento entre planetas/universos, colisiones, descargas obsoletas y reemplazos atómicos.
- [ ] Persistir NBT completo de chunks por identidad de planeta.
- [ ] Integrar block entities, POI, lighting, heightmaps y entidades guardadas en chunks descargados.
- [ ] Implementar journal durable, rollback y recuperación ante cierre abrupto.
- [x] Conectar el índice con el ciclo real de carga/descarga mediante ServerChunkEvents, manteniendo el mapeo en memoria y sin remapeo físico.
- [ ] Recién entonces habilitar remapeo físico de chunks y sincronización cliente/servidor.

**Límite de 0.14.0:** el índice es una estructura de coordinación en memoria. No escribe ni mueve chunks reales y no modifica los archivos de región vanilla.


### Fase 4 — Manifiesto persistente de chunks lógicos (0.15.0)

- [x] Mantener la identidad lógica por universo, planeta y coordenadas de chunk. [v0.15.0]
- [x] Persistir el inventario de chunks registrados mediante Overworld PersistentState. [v0.15.0]
- [x] Excluir del manifiesto los slots temporales de Minecraft, que se reconstruirán en runtime. [v0.15.0]
- [x] Validar versión de datos, UUID, duplicados, universo propietario y revisión al cargar. [v0.15.0]
- [x] Añadir comandos /ncs storage, /ncs storage register y /ncs storage unregister. [v0.15.0]
- [x] Añadir pruebas unitarias de inmutabilidad, aislamiento entre planetas, operaciones idempotentes y revisión. [v0.15.0]
- [ ] Implementar almacenamiento durable del payload NBT completo de cada chunk por identidad planetaria.
- [ ] Persistir block entities, POI, lighting, heightmaps y entidades de chunks descargados.
- [ ] Añadir journal/write-ahead log, checksums y recuperación ante cierre abrupto.
- [ ] Conectar la asignación de slots con los eventos reales de carga y descarga de chunks.
- [ ] Implementar remapeo físico con rollback y sincronización multijugador.

**Límite de 0.15.0:** el manifiesto guarda metadatos de identidad, no terreno ni datos de chunk. Los comandos registran la identidad del chunk actual, pero no modifican el chunk vanilla.



### Fase 4 — Archivo de snapshots NBT de chunks (0.16.0)

- [x] Capturar en el hilo del servidor un chunk Overworld que ya esté cargado, sin forzar una carga. [v0.16.0]
- [x] Utilizar el serializador nativo de Minecraft para obtener el NBT del chunk. [v0.16.0]
- [x] Guardar una copia comprimida fuera de los archivos de región vanilla, direccionada por universo/planeta/chunk. [v0.16.0]
- [x] Añadir un sobre binario versionado con identidad, coordenadas de origen, timestamp, longitud y SHA-256. [v0.16.0]
- [x] Escribir mediante archivo temporal, forzar el contenido y reemplazar atómicamente cuando el sistema lo permite. [v0.16.0]
- [x] Registrar /ncs storage snapshot y /ncs storage verify en el árbol Brigadier real y conectarlos al guardado/validación del archivo NBT. [v0.16.0]
- [x] Añadir pruebas de round-trip, separación de identidad, reemplazo, integridad, truncamiento y límites. [v0.16.0]
- [ ] Capturar y almacenar POI y datos de entidades de los archivos entity-region por separado.
- [x] Añadir un journal write-ahead por chunk lógico, con checksum propio y referencia al payload esperado. [v0.16.0]
- [x] Escribir y forzar el journal antes del payload; comprobar el archivo resultante antes de registrar el chunk. [v0.16.0]
- [x] Persistir el manifiesto mediante PersistentStateManager y añadir recuperación idempotente del chunk actual. [v0.16.0]
- [ ] Integrar capturas incrementales con el ciclo real de guardado/descarga de chunks.
- [ ] Implementar carga/restauración controlada de snapshots y validación contra versiones de datos.
- [ ] Implementar remapeo físico, rollback y sincronización multijugador.

**Límite de 0.16.0:** el archivo guarda una copia NBT comprimida del chunk actual; no cambia el chunk activo ni sustituye el almacenamiento vanilla. POI y los datos de entidades viven en almacenes separados y quedan fuera de este snapshot.


**Corrección 0.16.1:** se detectó que el almacén y el serializador existían, pero las subórdenes `snapshot` y `verify` no se habían añadido al árbol Brigadier registrado por el mod. El arreglo registra ambas rutas y conecta el snapshot con la captura del chunk actual y el archivo persistente; la verificación recarga el sobre, comprueba identidad y SHA-256 y muestra los metadatos. La fase permanece abierta hasta completar las pruebas manuales en un mundo de Minecraft.


### Fase 4 — Journal write-ahead y recuperación de snapshots (0.17.0)

- [x] Crear un registro binario por dirección lógica de chunk, separado por planeta y coordenadas. [v0.17.0]
- [x] Incluir identidad, coordenadas de origen, timestamp, longitud y SHA-256 esperado del payload. [v0.17.0]
- [x] Proteger el propio journal con checksum, tamaño fijo, validación estricta y escritura temporal con reemplazo atómico. [v0.17.0]
- [x] Escribir el intent antes de modificar el archivo NBT del snapshot. [v0.17.0]
- [x] Volver a leer y validar el snapshot escrito antes de modificar el manifiesto. [v0.17.0]
- [x] Guardar explícitamente el PersistentStateManager del Overworld después de registrar el chunk. [v0.17.0]
- [x] Añadir `/ncs storage recover` para validar el registro y reconciliar idempotentemente el manifiesto del chunk actual. [v0.17.0]
- [x] Retener el último registro por chunk para permitir repetir la reconciliación si un guardado posterior se interrumpe. [v0.17.0]
- [x] Añadir pruebas de round-trip, aislamiento, reemplazo, checksum del journal, truncamiento, identidad de universo y validación de metadatos. [v0.17.0]
- [x] Automatizar el escaneo/replay de todos los journals durante el arranque del servidor en `0.18.0`, validando cada payload antes de tocar el manifiesto. [v0.17.0]
- [ ] Integrar POI y datos de entidades de los archivos entity-region.
- [ ] Implementar restauración controlada del NBT en chunks descargados y validación de data versions.
- [ ] Añadir recuperación transaccional entre payload, POI, entidades y manifiesto.
- [ ] Integrar el almacenamiento en el ciclo real de carga/descarga de chunks y posteriormente habilitar remapeo físico.

**Límite de 0.17.0:** la recuperación era manual y se ejecutaba para el chunk actual. La versión 0.18.0 añade el escaneo/replay automático de todos los journals válidos al arrancar; las versiones siguen sin restaurar el NBT en el chunk activo ni sustituir los archivos region, y no incluyen POI o entidades descargadas.

### Fase 4 — Recuperación automática de snapshots al arrancar (0.18.0)

- [x] Enumerar los journals de todos los planetas y chunks del universo guardado. [v0.18.0]
- [x] Validar UUIDs de directorio, coordenadas canónicas, archivos regulares sin seguir enlaces simbólicos y checksums individuales. [v0.18.0]
- [x] Aislar registros corruptos: un journal inválido no impide recuperar otros registros válidos. [v0.18.0]
- [x] Verificar identidad, coordenadas de origen, timestamp, longitud y SHA-256 del payload antes de reconciliar el manifiesto. [v0.18.0]
- [x] Registrar los chunks recuperables de forma idempotente y guardar el PersistentStateManager del Overworld una sola vez al finalizar el lote. [v0.18.0]
- [x] Añadir resumen de recuperación al log del servidor y advertencias individuales para los archivos rechazados. [v0.18.0]
- [x] Añadir pruebas unitarias de escaneo multi-planeta, orden determinista, archivos corruptos y directorios vacíos. [v0.18.0]
- [ ] Probar el replay automático en un mundo real tras una salida abrupta y verificar que los chunks reaparecen en el manifiesto.
- [ ] Confirmar en servidor dedicado que un journal corrupto no impide el arranque ni la recuperación de otros chunks.

**Límite de 0.18.0:** la recuperación automática se ejecuta al iniciar el servidor y solo repara el manifiesto cuando el snapshot externo coincide exactamente con su journal. No restaura el NBT al chunk activo, no modifica archivos region vanilla y no incluye POI ni entidades almacenadas por separado. La fase permanece abierta hasta completar las pruebas manuales.

### Fase 4 — Recuperación incremental por lotes (0.19.0)

- [x] Convertir la recuperación automática en una sesión que conserva su cursor y contadores entre ticks. [v0.19.0]
- [x] Ejecutar la verificación de payloads desde ServerTickEvents.END_SERVER_TICK, procesando como máximo un snapshot por tick. [v0.19.0]
- [x] Mantener la validación de identidad, coordenadas, timestamp, tamaño y SHA-256 antes de registrar cada chunk. [v0.19.0]
- [x] Conservar el guardado único del manifiesto al completar todos los registros verificados. [v0.19.0]
- [x] Añadir progreso de recuperación con contadores de descubiertos, procesados, reconciliados, consistentes y rechazados. [v0.19.0]
- [x] Añadir un cursor de lotes inmutable y determinista, con validación de tamaño y sin saltos ni duplicados. [v0.19.0]
- [x] Añadir pruebas unitarias de límites por lote, orden, entradas vacías, tamaños inválidos e inmutabilidad. [v0.19.0]
- [ ] Comprobar en un mundo con varios snapshots que la recuperación avanza a lo largo de varios ticks y termina correctamente.
- [ ] Verificar que cerrar el servidor antes de completar el proceso permite repetir la recuperación en el siguiente arranque.
- [ ] Medir el impacto de la recuperación sobre TPS con un conjunto grande de snapshots.

**Límite de 0.19.0:** la enumeración de nombres de journals sigue ocurriendo al iniciar, pero la carga y verificación de payloads se distribuye a razón de un registro por tick. La operación solo repara el manifiesto; no restaura NBT en chunks activos, no reemplaza archivos region vanilla y no incluye POI ni datos de entidades. La fase permanece abierta hasta completar pruebas manuales y de rendimiento.

### Fase 4 — Verificación asíncrona de snapshots (0.20.0)

- [x] Mover la lectura de payloads y el cálculo de SHA-256 a un trabajador de disco dedicado. [v0.20.0]
- [x] Limitar a una sola verificación en vuelo para mantener una cola acotada. [v0.20.0]
- [x] Mantener la aplicación de registros al manifiesto y el guardado de PersistentStateManager en el hilo del servidor. [v0.20.0]
- [x] Evitar esperas activas: cada tick solo consulta si el trabajo anterior terminó y agenda el siguiente registro. [v0.20.0]
- [x] Cancelar el trabajo pendiente y cerrar el ejecutor al apagar el servidor; los journals retenidos permiten reintentar en el siguiente inicio. [v0.20.0]
- [x] Extraer el comparador journal/payload a una clase sin dependencias de Minecraft y probar digest, timestamp, coordenadas de origen y caso válido. [v0.20.0]
- [ ] Comprobar en un mundo real que los payloads se verifican mientras el servidor sigue atendiendo jugadores y ticks.
- [ ] Apagar el servidor durante una verificación y confirmar que la siguiente sesión vuelve a procesar el journal sin pérdida ni duplicados.
- [ ] Medir TPS y tiempo total de recuperación con varios snapshots grandes.

**Límite de 0.20.0:** solo las lecturas de payload y su validación se ejecutan en el trabajador. La enumeración inicial de journals y la actualización/guardado del manifiesto siguen en el hilo del servidor. No se restaura NBT en chunks activos ni se sustituyen los archivos region vanilla. La fase permanece abierta hasta pruebas manuales y mediciones.

### Fase 4 — Escaneo asíncrono del journal (0.21.0)

- [x] Mover la enumeración de directorios por planeta y archivos `.txn` al trabajador de disco dedicado. [v0.21.0]
- [x] Ejecutar en el trabajador el análisis de nombres, validación de UUID/coordenadas y lectura/verificación del checksum de cada journal. [v0.21.0]
- [x] Recoger el resultado inmutable del escaneo únicamente después de que el Future haya terminado, sin bloquear el hilo del servidor. [v0.21.0]
- [x] Mantener escaneo y verificación de payloads en un único trabajador secuencial y con concurrencia acotada. [v0.21.0]
- [x] Contabilizar y registrar incidencias del escaneo desde el hilo principal; el trabajador no modifica PersistentState ni objetos del mundo. [v0.21.0]
- [x] Exponer el estado del escaneo en progreso y añadir guardas CI para comprobar la ruta asíncrona. [v0.21.0]
- [ ] Probar con un mundo que contenga muchos journals y confirmar que el servidor continúa respondiendo durante el escaneo.
- [ ] Apagar el servidor durante el escaneo y comprobar que los journals retenidos se vuelven a procesar al reiniciar.
- [ ] Medir TPS, tiempo de escaneo y memoria máxima con un conjunto grande de registros.

**Límite de 0.21.0:** el escaneo inicial, la validación de journals y la verificación/lectura de payloads ya usan el trabajador de disco. El hilo del servidor sigue siendo responsable de actualizar y guardar el manifiesto. Esta versión no restaura snapshots NBT en chunks activos, no sustituye archivos region vanilla y no incorpora POI ni datos de entidades. La fase permanece abierta hasta las pruebas manuales y de rendimiento.

### Fase 4 — Canalización de recuperación con memoria acotada (0.22.0)

- [x] Añadir una API de escaneo streaming que emite registros y errores individuales sin acumular listas completas. [v0.22.0]
- [x] Mantener la API de escaneo tradicional como colector ordenado para compatibilidad y pruebas existentes. [v0.22.0]
- [x] Unificar escaneo del journal y verificación de payloads en el mismo trabajador secuencial. [v0.22.0]
- [x] Publicar únicamente resultados compactos en una cola limitada a 32 eventos; el trabajador aplica back-pressure cuando se llena. [v0.22.0]
- [x] Limitar a 8 resultados aplicados por tick y mantener los cambios/guardado del manifiesto en el hilo del servidor. [v0.22.0]
- [x] Añadir contadores de cola y límites al progreso/log de recuperación, más guardas CI del pipeline. [v0.22.0]
- [ ] Probar con cientos o miles de journals y confirmar que la memoria no crece con el total de registros.
- [ ] Confirmar que el servidor continúa respondiendo durante el llenado/vaciado de la cola.
- [ ] Apagar el servidor con la cola llena y confirmar que el siguiente arranque reintenta todos los journals retenidos.
- [ ] Medir TPS, uso máximo de memoria y tiempo total de recuperación.

**Límite de 0.22.0:** la memoria de resultados intermedios queda acotada por la cola de 32 eventos; el listado del sistema de archivos sigue dependiendo del iterador de directorio del proveedor. El trabajador realiza el escaneo y validación de payloads; el servidor aplica hasta ocho resultados por tick y guarda el manifiesto al finalizar. No se restaura NBT en chunks activos, no se sustituyen archivos region vanilla y no se incluyen POI ni entidades. La fase permanece abierta hasta pruebas manuales y mediciones.



### Fase 4 — Observabilidad de recuperación en ejecución (0.23.0)

- [x] Añadir `/ncs storage recovery` para consultar el estado de la recuperación automática en curso. [v0.23.0]
- [x] Mostrar contadores de registros descubiertos, procesados, reconciliados, consistentes y rechazados. [v0.23.0]
- [x] Mostrar actividad del trabajador, ocupación/capacidad de la cola y límite de aplicación por tick. [v0.23.0]
- [x] Mantener el comando estrictamente de solo lectura, sin acceso a archivos ni mutaciones del manifiesto. [v0.23.0]
- [x] Permitir la consulta desde jugador y consola del servidor. [v0.23.0]
- [x] Verificar en un servidor dedicado que el comando refleja cambios de progreso mientras se recuperan muchos snapshots. [v0.23.0]
- [x] Confirmar que la consulta funciona con cola vacía, parcialmente llena y bajo back-pressure. [v0.23.0]
- [x] Comprobar el mensaje cuando no hay recuperación activa y después de completar la recuperación. [v0.23.0]

**Límite de 0.23.0:** la nueva interfaz solo expone métricas de la sesión en memoria; no cambia el formato de journal, el payload, el ritmo de recuperación ni la persistencia. No restaura NBT en chunks activos ni integra POI/entidades. La fase requiere pruebas manuales antes de cerrarse.

### Fase 4 — Commit asíncrono de snapshots (0.24.0)

- [x] Mantener la serialización NBT del chunk vivo en el hilo del servidor, donde Minecraft permite acceder al estado del mundo. [v0.24.0]
- [x] Mover la escritura del journal, escritura atómica del payload y lectura/verificación posterior a un trabajador de disco dedicado. [v0.24.0]
- [x] Limitar el servicio a un commit en vuelo para evitar una cola no acotada de payloads grandes. [v0.24.0]
- [x] Aplicar el registro al manifiesto y guardar PersistentState únicamente desde el hilo principal, después de recibir confirmación de disco. [v0.24.0]
- [x] Retener el journal durante fallos y cancelaciones para que la recuperación al siguiente arranque pueda reconciliar transacciones incompletas. [v0.24.0]
- [x] Añadir pruebas unitarias de commit completo, rechazo de payload inconsistente y reemplazo coherente de snapshot. [v0.24.0]
- [x] Verificar dentro del juego que `/ncs storage snapshot` responde inmediatamente con el commit en cola y notifica al jugador al finalizar. [v0.24.0]
- [x] Verificar que el servidor sigue atendiendo jugadores mientras se fuerza carga de disco durante un snapshot. [v0.24.0]
- [x] Interrumpir el servidor durante el commit y comprobar el comportamiento del journal/payload en el siguiente arranque. [v0.24.0]
- [x] Medir TPS y memoria con snapshots de distinto tamaño y confirmar que solo existe un commit simultáneo. [v0.24.0]

**Límite de 0.24.0:** la serialización NBT del chunk sigue siendo una operación del hilo del servidor; el acceso al mundo y al manifiesto permanece fuera del trabajador. Solo la parte de filesystem se ejecuta asíncronamente. La captura automática en unload, restauración NBT a chunks activos, sustitución de archivos region vanilla, POI y datos de entidades siguen pendientes.

### Fase 4 — Verificación manual asíncrona del snapshot (0.25.0)

- [x] Mover la lectura del journal, lectura del payload y SHA-256 fuera del hilo del servidor para `/ncs storage verify`. [v0.25.0]
- [x] Comparar identidad, coordenadas de origen, timestamp, tamaño y digest del payload contra el registro write-ahead. [v0.25.0]
- [x] Devolver al hilo principal únicamente metadatos pequeños de verificación, sin retener el NBT comprimido en el resultado pendiente. [v0.25.0]
- [x] Mantener el comando no bloqueante: informar que la verificación fue puesta en cola y notificar el resultado al completar. [v0.25.0]
- [x] Serializar verificaciones y commits mediante el mismo trabajador de disco y rechazar operaciones simultáneas. [v0.25.0]
- [x] Evitar verificaciones durante la recuperación automática inicial y cancelar el Future pendiente al apagar el servidor. [v0.25.0]
- [x] Añadir tests de pareja journal/payload válida, journal ausente y snapshot reemplazado parcialmente/inconsistente. [v0.25.0]
- [x] Comprobar en juego que `/ncs storage verify` devuelve inmediatamente el estado encolado. [v0.25.0]
- [x] Verificar que el resultado final confirma `journal-matched=true` y conserva el estado del manifiesto. [v0.25.0]
- [x] Corromper el payload o el journal y confirmar que la verificación rechaza la pareja sin modificar el manifiesto. [v0.25.0]
- [x] Ejecutar verificación y snapshot consecutivos y confirmar que nunca se solapan operaciones. [v0.25.0]

**Límite de 0.25.0:** la validación manual del journal/payload pasa al trabajador único, pero no restaura NBT en el chunk activo ni modifica el manifiesto. La serialización de chunks vivos y la aplicación de datos Minecraft continúan en el hilo del servidor. La recuperación automática conserva su propio trabajador y cola limitada.

### Fase 4 — Auditoría integral de snapshots (0.26.0)

- [x] Añadir un auditor de solo lectura que procesa journals de forma streaming y valida cada payload asociado. [v0.26.0]
- [x] Detectar journals válidos, incidencias de journal, parejas payload/journal inválidas y payloads ausentes. [v0.26.0]
- [x] Recorrer los directorios de planetas sin materializar listas completas y detectar payloads huérfanos. [v0.26.0]
- [x] Identificar rutas de payload malformadas, archivos temporales y entradas simbólicas inseguras sin seguir symlinks. [v0.26.0]
- [x] Mantener toda la lectura/verificación de archivos en el trabajador de almacenamiento; el hilo del servidor solo recibe un resumen compacto. [v0.26.0]
- [x] Añadir `/ncs storage audit` como comando asíncrono y estrictamente no destructivo. [v0.26.0]
- [x] Rechazar auditorías concurrentes con snapshots/verificaciones y bloquearlas durante la recuperación automática inicial. [v0.26.0]
- [x] Cancelar el Future de auditoría durante el apagado del servidor. [v0.26.0]
- [x] Añadir pruebas unitarias de parejas válidas, payload corrupto, payload huérfano, payload ausente, rutas malformadas y symlinks. [v0.26.0]
- [x] Probar `/ncs storage audit` en un mundo con varios planetas y snapshots válidos, y comparar los totales con los archivos reales. [v0.26.0]
- [x] Corromper un payload y comprobar que se cuenta como pareja inválida sin alterar ningún archivo. [v0.26.0]
- [x] Añadir un payload huérfano y un archivo temporal, y comprobar que ambos aparecen en el resumen. [v0.26.0]
- [x] Confirmar que el servidor sigue respondiendo durante una auditoría de un archivo grande. [v0.26.0]
- [x] Confirmar que la auditoría no crea, elimina ni modifica journals, payloads ni manifiestos. [v0.26.0]

**Límite de 0.26.0:** la auditoría no repara ni elimina archivos; solo clasifica el estado del archivo y sus parejas journal/payload. La restauración de snapshots en chunks activos, el almacenamiento de POI y las regiones de entidades siguen fuera de este incremento.

### Fase 4 — Vista previa de reconciliación del manifiesto (0.27.0)

- [x] Añadir un reconciliador de solo lectura que compara el manifiesto persistente con parejas journal/payload verificadas. [v0.27.0]
- [x] Clasificar por separado las entradas del manifiesto que tienen snapshot verificable, las que no lo tienen y los snapshots verificados que faltan en el manifiesto. [v0.27.0]
- [x] Excluir del conjunto de candidatos cualquier journal con payload ausente, corrupto o con metadatos/SHA-256 inconsistentes. [v0.27.0]
- [x] Mantener el escaneo del journal y la verificación de cada payload en el trabajador de almacenamiento, usando recorrido streaming. [v0.27.0]
- [x] Limitar las muestras de direcciones devueltas a cinco por categoría y no retener un inventario completo del archivo. [v0.27.0]
- [x] Añadir `/ncs storage reconcile-preview`, asíncrono, con revisión del manifiesto y resumen explícito de solo lectura. [v0.27.0]
- [x] Impedir operaciones de escritura/recuperación del manifiesto mientras la vista previa esté en curso; cancelar su Future al apagar el servidor. [v0.27.0]
- [x] Añadir pruebas unitarias de estado consistente, candidatos válidos, entradas sin snapshot, payload corrupto, muestras acotadas y journal malformado. [v0.27.0]
- [x] Extender CI para comprobar que la clase, el resultado y el comando están incluidos en el JAR. [v0.27.0]
- [x] En un mundo de prueba con un snapshot ya registrado, ejecutar `/ncs storage reconcile-preview` y comprobar que aparece como coincidente, sin candidatos ni entradas faltantes. [v0.27.0]
- [x] Crear un snapshot válido, retirar su entrada del manifiesto mediante `/ncs storage unregister` en ese chunk y comprobar que aparece como candidato, sin que el comando lo registre automáticamente. [v0.27.0]
- [x] Registrar un chunk sin snapshot con `/ncs storage register` y comprobar que aparece como entrada sin snapshot verificable, sin sugerir su eliminación. [v0.27.0]
- [x] Corromper un payload previamente válido y comprobar que no se ofrece como candidato; comparar con `/ncs storage audit`. [v0.27.0]
- [x] Ejecutar la vista previa sobre un archivo de varios snapshots y confirmar que el servidor sigue respondiendo y que el manifiesto/journals/payloads no cambian. [v0.27.0]

**Límite de 0.27.0:** la vista previa solo cuenta y muestra muestras acotadas; no aplica altas ni bajas al manifiesto, no repara journals, no elimina payloads y no restaura datos NBT en chunks activos. Las decisiones de reparación automática y restauración continúan reservadas para fases posteriores.

### Fase 4 — Recuperación manual asíncrona de snapshots (0.28.0)

- [x] Extraer la verificación de journal/payload de la recuperación manual a un servicio de almacenamiento independiente de Minecraft. [v0.28.0]
- [x] Leer el registro journal y cargar/verificar el payload en el trabajador de disco dedicado. [v0.28.0]
- [x] Devolver solo metadatos compactos y distinguir un journal ausente de un snapshot inválido. [v0.28.0]
- [x] Mantener la actualización del manifiesto y su guardado persistente en el hilo del servidor, únicamente después de verificar correctamente el snapshot. [v0.28.0]
- [x] Hacer que `/ncs storage recover` se encole de forma asíncrona y devuelva feedback inmediato. [v0.28.0]
- [x] Bloquear recuperación durante el escaneo automático inicial y excluirla de otras operaciones de disco concurrentes. [v0.28.0]
- [x] Cancelar la tarea pendiente durante el apagado del servidor. [v0.28.0]
- [x] Añadir pruebas unitarias para parejas válidas, journal ausente, payload ausente, payload corrupto y snapshots no coincidentes. [v0.28.0]
- [x] Extender CI para comprobar que el verificador está empaquetado y que el comando usa la ruta asíncrona. [v0.28.0]
- [x] Con un snapshot válido ya registrado, ejecutar `/ncs storage recover`; debe confirmar que sigue consistente y no duplicar entradas ni aumentar la revisión innecesariamente. [v0.28.0]
- [x] Retirar del manifiesto la entrada de un chunk que conserva un snapshot válido y ejecutar la recuperación; debe restaurar el registro y guardarlo. [v0.28.0]
- [x] Ejecutar la recuperación en un chunk sin journal; debe indicar que no hay registro y dejar el manifiesto intacto. [v0.28.0]
- [x] En una copia del mundo, corromper el payload de un snapshot y ejecutar la recuperación; debe rechazarlo y no actualizar el manifiesto. [v0.28.0]
- [x] Ejecutar recuperación con un payload grande y comprobar que el servidor sigue respondiendo; verificar que el journal y el payload se conservan. [v0.28.0]

**Límite de 0.28.0:** esta operación verifica y reconcilia únicamente la entrada del chunk actual en el manifiesto. No carga el NBT en el chunk vivo, no captura chunks automáticamente al descargarse y no maneja POI ni datos de entidades.

### Fase 4 — Seguimiento del ciclo de vida de chunks reales (0.29.0)

- [x] Crear un adaptador de ciclo de vida independiente de Minecraft alrededor del índice bidireccional de chunks. [v0.29.0]
- [x] Registrar bindings cuando un chunk entra al Overworld con el generador nativo de planeta cuadrado. [v0.29.0]
- [x] Liberar el binding al descargar el chunk, validando la ranura esperada para ignorar callbacks obsoletos. [v0.29.0]
- [x] Mantener una instancia del índice por mundo/servidor y limpiar su estado al finalizar el servidor. [v0.29.0]
- [x] Mantener por ahora coordenadas lógicas y slots físicos iguales; no mover ni reescribir chunks. [v0.29.0]
- [x] Añadir `/ncs storage mapping` para consultar cantidad de chunks activos y revisión del índice. [v0.29.0]
- [x] Añadir pruebas unitarias para load/unload, idempotencia, slots reutilizados, colisiones e inmutabilidad del snapshot. [v0.29.0]
- [x] Extender CI para verificar el adaptador, ambos eventos Fabric y el comando de diagnóstico. [v0.29.0]
- [x] En un mundo con el preset Square Planet, ejecutar `/ncs storage mapping` al entrar y confirmar que muestra chunks activos. [v0.29.0]
- [x] Alejarse lo suficiente para forzar descargas y comprobar que el contador baja al recibir eventos unload. [v0.29.0]
- [x] Regresar a una zona descargada y comprobar que los bindings se recrean sin duplicados. [v0.29.0]
- [x] Explorar con dos jugadores y verificar que el índice representa la unión de chunks activos sin colisiones. [v0.29.0]
- [x] Reiniciar el servidor y confirmar que el índice runtime se reconstruye desde cero, sin alterar manifiestos ni payloads. [v0.29.0]

**Límite de 0.29.0:** el índice solo refleja residencia de chunks del Overworld que usa el generador nativo del planeta cuadrado. El mapeo es temporal y sus coordenadas lógicas y físicas siguen siendo idénticas; no persiste NBT, no captura automáticamente al descargar, no restaura chunks y no habilita todavía varios planetas simultáneos.

### Fase 4 — Captura automática al descargar chunks registrados (0.30.0)

- [x] Capturar el objeto WorldChunk directamente durante ServerChunkEvents.CHUNK_UNLOAD, mientras Fabric garantiza que todavía está presente en el mundo. [v0.30.0]
- [x] Limitar la captura a chunks incluidos previamente en el manifiesto persistente; los chunks no registrados conservan exclusivamente el guardado vanilla. [v0.30.0]
- [x] Reutilizar el formato NBT comprimido, el journal write-ahead y el committer verificado existentes. [v0.30.0]
- [x] Mantener la serialización de Minecraft en el hilo del servidor y ejecutar journal/payload I/O en el worker dedicado. [v0.30.0]
- [x] Acotar el worker a un hilo y una tarea en cola, con un máximo de dos snapshots retenidos y deduplicación por identidad lógica. [v0.30.0]
- [x] Evitar capturas automáticas durante recuperación inicial u otra operación manual de almacenamiento. [v0.30.0]
- [x] Añadir `/ncs storage auto-capture` para mostrar alcance, manifiesto, cola y límites actuales. [v0.30.0]
- [x] Cancelar tareas pendientes al detener el servidor y conservar el journal para recuperación posterior cuando corresponda. [v0.30.0]
- [x] Añadir pruebas unitarias de capacidad, duplicados, liberación/reintento e identidad entre planetas. [v0.30.0]
- [x] Extender CI para validar la cola, la captura desde el evento unload, el comando y las clases empaquetadas. [v0.30.0]
- [x] Registrar un chunk con `/ncs storage register`, modificar bloques y descargarlo; confirmar en el log el commit automático. [v0.30.0]
- [x] Volver al chunk y ejecutar `/ncs storage verify`; comprobar que journal y payload coinciden con el último snapshot. [v0.30.0]
- [x] Confirmar que un chunk no registrado no crea journal ni payload al descargarse. [v0.30.0]
- [x] Provocar varias descargas seguidas y comprobar que la cola nunca supera 2/2; si se llena, confirmar que el guardado vanilla continúa. [v0.30.0]
- [x] Reiniciar el servidor y ejecutar `/ncs storage audit`; confirmar que las capturas automáticas terminadas siguen siendo verificables. [v0.30.0]

**Límite de 0.30.0:** solo se capturan chunks del Overworld con el generador Square Planet que ya estén inscritos en el manifiesto. El snapshot se serializa en el hilo del servidor durante el evento unload; únicamente el commit de journal/payload corre en segundo plano. Si la cola está llena, se omite la copia del archivo de No Cube's Sky y se deja intacto el guardado vanilla. Esta versión no restaura NBT, no remapea físicamente chunks y no añade persistencia independiente para POI ni regiones de entidades.

### Fase 4 — Preflight NBT de restauración de snapshots (0.31.0)

- [x] Leer el journal y el payload asociado en el trabajador de almacenamiento y validar identidad, origen, timestamp, tamaño y SHA-256. [v0.31.0]
- [x] Descomprimir y analizar el NBT vanilla con un parser JDK acotado a 128 MiB, profundidad 64 y hasta 1.000.000 de elementos por colección. [v0.31.0]
- [x] Verificar que xPos/zPos coinciden con las coordenadas de origen registradas por el journal. [v0.31.0]
- [x] Validar DataVersion, Status y la lista NBT `sections` (minúscula, formato vanilla); contar `block_entities` cuando el campo está presente. [v0.31.0]
- [x] Devolver únicamente metadatos compactos; no retener el NBT ni crear objetos Chunk. [v0.31.0]
- [x] Añadir /ncs storage restore-preview como operación asíncrona, de solo lectura y mutuamente excluyente con las demás operaciones de snapshots. [v0.31.0]
- [x] Cancelar el Future pendiente durante el apagado del servidor. [v0.31.0]
- [x] Añadir tests de NBT válido, coordenadas incorrectas, campos requeridos ausentes, gzip inválido y journal/payload discordantes. [v0.31.0]
- [x] Extender CI para verificar el inspector, su límite NBT y el comando. [v0.31.0]
- [x] Capturar un snapshot real y ejecutar /ncs storage restore-preview; comprobar que muestra DataVersion, estado, secciones y block entities. [v0.31.0]
- [x] Corromper una copia del payload o cambiar las coordenadas NBT y confirmar que el preflight la rechaza sin modificar archivos ni mundo. [v0.31.0]
- [x] Ejecutar el preflight con un payload grande y confirmar que el servidor sigue respondiendo mientras el worker procesa el archivo. [v0.31.0]
- [x] Comparar los tamaños y SHA-256 del journal/payload antes y después; deben permanecer idénticos. [v0.31.0]
- [x] Ejecutar /ncs storage verify después del preflight y confirmar que el snapshot sigue siendo verificable. [v0.31.0]

**Límite de 0.31.0:** este preflight demuestra integridad del journal/payload y estructura básica del NBT, pero no invoca ChunkSerializer.deserialize, DataFixer, POI storage ni Entity storage. No restaura bloques, block entities, entidades, ticks, heightmaps o iluminación en el mundo vivo. restore-applied=false siempre; la restauración transaccional se mantiene para una fase posterior.

### Fase 4 — Preparación de restauración con DataFixer (0.32.0)

- [x] Revalidar journal, payload, coordenadas y NBT mediante el preflight acotado de 0.31.0 antes de iniciar cualquier conversión. [v0.32.0]
- [x] Ejecutar `DataFixTypes.CHUNK` con el DataFixer de Minecraft para avanzar desde el DataVersion del snapshot al DataVersion actual del servidor. [v0.32.0]
- [x] Rechazar snapshots de una versión futura; no intentar downgrade ni reinterpretar datos desconocidos. [v0.32.0]
- [x] Comprobar después de DataFixer que coordenadas y campos estructurales esenciales del chunk siguen siendo válidos y que DataVersion coincide con el destino. [v0.32.0]
- [x] Persistir el resultado como archivo preparado independiente bajo `.prepared-snapshots`, con formato versionado, identidad, versión origen/destino, digest del snapshot fuente, digest del NBT preparado y reemplazo atómico. [v0.32.0]
- [x] Mantener el snapshot original y su journal sin cambios; el proceso no accede al mundo vivo ni restaura el chunk. [v0.32.0]
- [x] Exponer `/ncs storage prepare-restore` como operación asíncrona, ejecutada en el worker de almacenamiento y mutuamente excluyente con otras operaciones de snapshots. [v0.32.0]
- [x] Añadir cancelación al apagar el servidor y reportar versión origen/destino, hashes y ubicación del archivo preparado. [v0.32.0]
- [x] Añadir pruebas de round-trip, procedencia, reemplazo de solo el archivo preparado, corrupción del payload, aislamiento de universo y rechazo de downgrade. [v0.32.0]
- [x] Extender CI para verificar clases empaquetadas, comando y llamada a DataFixer. [v0.32.0]
- [x] Capturar un snapshot real de un chunk modificado, ejecutar `/ncs storage prepare-restore` y comprobar que aparece el archivo `.ncr`. [v0.32.0]
- [x] Comparar SHA-256 del `.ncp` y `.txn` antes/después; ambos deben permanecer idénticos. [v0.32.0]
- [x] Ejecutar `/ncs storage restore-preview` y `/ncs storage verify` sobre el snapshot original después de preparar; ambos deben seguir aprobados. [v0.32.0]
- [x] Ejecutar preparación dos veces y comprobar que solo se reemplaza el archivo preparado, sin crear temporales residuales ni alterar el original. [v0.32.0]
- [x] Corromper una copia del snapshot o intentar preparar un DataVersion futuro; la operación debe rechazarse sin escribir un nuevo archivo preparado válido. [v0.32.0]

**Límite de 0.32.0:** prepara una copia NBT normalizada para la versión actual de Minecraft y conserva el snapshot de origen. No inserta la copia en un chunk, no escribe archivos de región vanilla y no aplica block entities, POI, entidades, ticks, heightmaps o iluminación. Tampoco constituye todavía una restauración transaccional ni habilita remapeo físico.

### Fase 4 — Plan transaccional de restauración de chunks (0.33.0)

- [x] Añadir un journal binario durable por chunk lógico, con UUID de transacción, identidad, DataVersions, hashes de fuente/preparado y checksum del registro. [v0.33.0]
- [x] Escribir el journal mediante archivo temporal, force y reemplazo atómico; rechazar enlaces simbólicos y registros malformados. [v0.33.0]
- [x] Implementar una máquina de estados estricta: PLANNED → APPLYING → COMMITTED o ROLLBACK_REQUIRED → ROLLED_BACK; validar estado esperado, ID de transacción y transiciones permitidas. [v0.33.0]
- [x] Impedir crear otro plan mientras exista una transacción no terminal para el mismo chunk. [v0.33.0]
- [x] Validar en un servicio independiente que el snapshot .ncp/.txn actual coincide con la procedencia del .ncr, incluidos identidad, hashes, DataVersions, coordenadas y estructura NBT. [v0.33.0]
- [x] Crear el registro PLANNED solo después de verificar la pareja fuente/preparada; no abrir ni modificar el chunk vivo. [v0.33.0]
- [x] Añadir /ncs storage restore-plan y /ncs storage restore-plan-status, con I/O en el worker dedicado y exclusión con otras operaciones de almacenamiento. [v0.33.0]
- [x] Cancelar resultados pendientes al apagar el servidor. [v0.33.0]
- [x] Añadir pruebas de plan correcto, snapshot fuente obsoleto, coordenadas discordantes, plan duplicado, transiciones inválidas, ID obsoleto, checksum y truncamiento. [v0.33.0]
- [x] Extender CI para comprobar las nuevas clases empaquetadas y ambos comandos. [v0.33.0]
- [x] Preparar un snapshot real con /ncs storage prepare-restore y crear el plan con /ncs storage restore-plan; comprobar state=PLANNED. [v0.33.0]
- [x] Consultar /ncs storage restore-plan-status y confirmar que conserva el mismo UUID de transacción, estado y hashes después de reiniciar el servidor. [v0.33.0]
- [x] Cambiar el snapshot fuente tras preparar una copia en un mundo de prueba y confirmar que la creación del plan rechaza el .ncr obsoleto. [v0.33.0]
- [x] Ejecutar el plan dos veces sin cerrar la transacción; el segundo intento se rechaza y conserva el primer UUID. [v0.33.0]
- [x] Confirmar que el chunk del mundo, su .ncp, .txn y .ncr no cambian al crear o consultar el plan. [v0.33.0]

**Límite de 0.33.0:** registra una intención durable y verificable, pero no cambia el chunk vivo ni el archivo de región vanilla. La máquina de estados define transiciones para la futura aplicación/rollback, pero esta versión solo crea y consulta el estado PLANNED; no marca APPLYING, COMMITTED ni ROLLED_BACK.

### Fase 4 — Captura durable del respaldo de rollback (0.34.0)

- [x] Serializar únicamente el chunk vivo ya cargado usando ChunkSerializer en el hilo del servidor; no forzar nuevas cargas ni descargar el chunk. [v0.34.0]
- [x] Requerir un plan durable en estado PLANNED y vincular el respaldo al UUID exacto de esa transacción. [v0.34.0]
- [x] Revalidar la procedencia del snapshot fuente y del .ncr preparado contra el journal de transacción antes de guardar un respaldo. [v0.34.0]
- [x] Validar identidad NBT, coordenadas y DataVersion del chunk vivo; exigir coincidencia con targetDataVersion del plan. [v0.34.0]
- [x] Persistir el respaldo bajo .restore-backups en un formato binario versionado, con SHA-256 del payload y checksum del envelope completo. [v0.34.0]
- [x] Hacer escritura temporal con force y movimiento atómico; rechazar rutas simbólicas, archivos corruptos y el reemplazo de respaldos ya existentes para el mismo UUID. [v0.34.0]
- [x] Añadir /ncs storage restore-backup y /ncs storage restore-backup-status; serialización en el hilo del servidor y verificación/escritura/lectura de disco en el worker dedicado. [v0.34.0]
- [x] Mantener la transacción en PLANNED; la captura no avanza el estado ni modifica chunks, POI, entidades o archivos de región vanilla. [v0.34.0]
- [x] Cancelar las tareas pendientes durante el apagado del servidor y mantener la exclusión mutua con otras operaciones de almacenamiento. [v0.34.0]
- [x] Añadir tests de round-trip, checksum, truncamiento, identidad de transacción, universo ajeno, no sobrescritura, ausencia de plan, DataVersion discordante y artefacto preparado obsoleto. [v0.34.0]
- [x] Extender CI para comprobar las clases del respaldo y ambos comandos. [v0.34.0]
- [x] Con un plan PLANNED real y el chunk de destino cargado, ejecutar /ncs storage restore-backup; guarda un .nbk y muestra el mismo UUID del plan. [v0.34.0]
- [x] Ejecutar /ncs storage restore-backup-status; devuelve status=verified, DataVersion, tamaño y SHA-256 coincidentes. [v0.34.0]
- [x] Reiniciar el servidor y volver a ejecutar /ncs storage restore-backup-status; el respaldo sigue verificándose con el mismo UUID y hash. [v0.34.0]
- [x] Repetir /ncs storage restore-backup para la misma transacción; rechaza el reemplazo y conserva exactamente el archivo original. [v0.34.0]
- [x] Corromper una copia del .nbk o probar un plan con .ncr obsoleto/DataVersion discordante; la verificación/captura lo rechaza sin modificar el mundo ni el respaldo previo. [v0.34.0]

**Límite de 0.34.0:** crea y verifica una imagen de rollback del chunk actualmente cargado, pero no aplica el snapshot preparado. No cambia el estado PLANNED, no escribe regiones vanilla y todavía no restaura bloques, block entities, POI, entidades, ticks, heightmaps o iluminación. La aplicación transaccional y la recuperación real tras una interrupción siguen pendientes.

### Fase 4 — Preflight integral de los artefactos de restauración (0.35.0)

- [x] Validar en una única operación el journal fuente, el payload .ncp, el snapshot preparado .ncr, el plan transaccional y el respaldo .nbk. [v0.35.0]
- [x] Exigir estado PLANNED y comprobar que el UUID del respaldo coincide exactamente con el UUID del plan. [v0.35.0]
- [x] Verificar identidad lógica, coordenadas NBT, DataVersions, procedencia y SHA-256 de los tres payloads. [v0.35.0]
- [x] Revalidar el checksum del envelope del respaldo y la estructura NBT tanto del preparado como del rollback. [v0.35.0]
- [x] Devolver solo metadatos compactos con tamaños, hashes, DataVersions, secciones y block entities; no retener NBT en el resultado. [v0.35.0]
- [x] Añadir /ncs storage restore-preflight como operación de solo lectura y asíncrona en el worker dedicado. [v0.35.0]
- [x] Mantener exclusión mutua con todas las operaciones de almacenamiento y cancelar el Future durante el apagado. [v0.35.0]
- [x] Añadir tests para el caso válido, backup ausente, fuente/preparado obsoleto, backup corrupto y estado de transacción no permitido. [v0.35.0]
- [x] Extender CI para comprobar la clase empaquetada, el handler y el comando. [v0.35.0]
- [x] Crear un snapshot, preparar el NBT, crear el plan y capturar el rollback; ejecutar /ncs storage restore-preflight y confirmar transaction UUID y los tres hashes. [v0.35.0]
- [x] Reiniciar el servidor y repetir /ncs storage restore-preflight; produce el mismo UUID y SHA-256 para fuente, preparado y respaldo. [v0.35.0]
- [x] Retirar o renombrar el archivo .nbk en un mundo de prueba; el preflight lo rechaza sin crear archivos ni tocar el chunk. [v0.35.0]
- [x] Corromper una copia del .ncr o del .nbk; el preflight detecta el hash/checksum incorrecto y no reporta chunk-nbt-inputs=verified. [v0.35.0]
- [x] Mover la transacción fuera de PLANNED o cambiar la procedencia fuente; el preflight rechaza el conjunto y preserva todos los archivos. [v0.35.0]

**Límite de 0.35.0:** demuestra que los tres artefactos de NBT pertenecen a un mismo plan válido y están íntegros. No significa que la restauración completa esté lista: POI y regiones de entidades no están incluidas, no se aplica ChunkSerializer.deserialize, no se altera el chunk ni se avanza a APPLYING.

### Fase 4 — Autorización durable previa a la aplicación (0.36.0)

- [x] Añadir el estado no terminal READY_TO_APPLY con código persistente nuevo, preservando los códigos de los estados anteriores. [v0.36.0]
- [x] Restringir el grafo durable a PLANNED → READY_TO_APPLY → APPLYING → COMMITTED o ROLLBACK_REQUIRED → ROLLED_BACK. [v0.36.0]
- [x] Rechazar la transición directa PLANNED → APPLYING para impedir saltarse la barrera de validación y backup. [v0.36.0]
- [x] Implementar PlanetChunkRestoreArmer, que ejecuta el preflight integral de fuente, preparado, plan y rollback antes de autorizar la transacción. [v0.36.0]
- [x] Persistir READY_TO_APPLY únicamente tras validar todos los artefactos y usando el UUID y estado esperado del plan. [v0.36.0]
- [x] Añadir /ncs storage restore-arm en el worker de almacenamiento, con exclusión mutua, mensajes de éxito/error y cancelación durante el apagado. [v0.36.0]
- [x] Mostrar los hashes de fuente, preparado y backup junto al UUID y nuevo estado autorizado. [v0.36.0]
- [x] Mantener la operación sin cambios en chunks, block entities, POI, entidades ni archivos de región vanilla. [v0.36.0]
- [x] Añadir tests de autorización válida, backup ausente, preparado corrupto, doble autorización y estados fuera de secuencia. [v0.36.0]
- [x] Extender CI para comprobar el nuevo estado, la clase empaquetada, ArmResult y el comando. [v0.36.0]
- [x] Con los cuatro artefactos válidos, ejecutar /ncs storage restore-arm; debe mostrar el mismo UUID y state=READY_TO_APPLY. [v0.36.0]
- [x] Ejecutar /ncs storage restore-plan-status y confirmar que READY_TO_APPLY queda guardado en el journal. [v0.36.0]
- [x] Reiniciar el servidor y consultar el estado; READY_TO_APPLY debe persistir con el mismo UUID y hashes. [v0.36.0]
- [x] Repetir /ncs storage restore-arm para esa misma transacción; debe rechazar la segunda autorización sin cambiar el UUID ni la fecha de actualización. [v0.36.0]
- [x] Retirar/corromper el backup o el preparado antes de armar; el comando debe rechazar la autorización y conservar la transacción en PLANNED. [v0.36.0]

**Límite de 0.36.0:** READY_TO_APPLY es una autorización durable, no una restauración. No inicia APPLYING, no deserializa el NBT, no cambia el chunk vivo y no escribe regiones vanilla. POI, regiones de entidades y recuperación de una aplicación interrumpida siguen siendo trabajo futuro.



### Fase 4 — Clasificación de recuperación transaccional (0.37.0)

- [x] Marcar como validadas las cinco pruebas manuales de 0.36.0 después de la confirmación del usuario. [v0.37.0]
- [x] Añadir un clasificador de solo lectura para PLANNED, READY_TO_APPLY, APPLYING, ROLLBACK_REQUIRED, COMMITTED y ROLLED_BACK. [v0.37.0]
- [x] Diferenciar un journal inexistente de un registro corrupto o incompatible. [v0.37.0]
- [x] Exponer `/ncs storage restore-recovery-preview` para el chunk lógico actual. [v0.37.0]
- [x] Ejecutar la lectura del journal en el worker acotado, con exclusión mutua y cancelación durante el apagado. [v0.37.0]
- [x] Añadir pruebas para todos los estados, journal inexistente/corrupto y conservación byte a byte durante la consulta. [v0.37.0]
- [x] Extender CI para verificar la clase empaquetada y el handler/comando. [v0.37.0]
- [x] Con una transacción en PLANNED, ejecutar `/ncs storage restore-recovery-preview`; debe informar que aún no se ha iniciado la aplicación. [v0.37.0]
- [x] Después de `restore-arm`, repetir la vista previa; debe identificar READY_TO_APPLY como autorizado pero todavía no aplicado. [v0.37.0]
- [x] En una copia de prueba, avanzar una transacción a APPLYING y ejecutar la vista previa; debe marcarla como ambigua y nunca intentar reanudarla. [v0.37.0]
- [x] En una copia de prueba, avanzar a ROLLBACK_REQUIRED; debe indicar que el respaldo debe verificarse antes de cualquier rollback. [v0.37.0]
- [x] Repetir la consulta y comparar el journal antes/después; UUID, estado, timestamps y bytes deben permanecer idénticos. [v0.37.0]

**Límite de 0.37.0:** el clasificador consulta únicamente el journal `.rtx`. No verifica `.ncp`, `.ncr` ni `.nbk`, no inspecciona el chunk vivo y no declara recuperable un APPLYING o ROLLBACK_REQUIRED. No reanuda, no revierte y no modifica datos de Minecraft.


### Fase 4 — Revalidación de artefactos durante recuperación (0.38.0)

- [x] Marcar como validadas las cinco pruebas manuales de 0.37.0 tras la confirmación del usuario. [v0.38.0]
- [x] Reutilizar el preflight integral de fuente, preparado, plan y rollback sin limitarlo a PLANNED en la ruta de recuperación. [v0.38.0]
- [x] Mantener `restore-preflight` y `restore-arm` restringidos a PLANNED para no cambiar las garantías de fases anteriores. [v0.38.0]
- [x] Revalidar identidad, procedencia, coordenadas, DataVersions, NBT y SHA-256 de `.ncp`, `.ncr` y `.nbk` en PLANNED, READY_TO_APPLY, APPLYING y ROLLBACK_REQUIRED. [v0.38.0]
- [x] Volver a leer el journal al finalizar y rechazar resultados si el UUID, estado o metadatos cambiaron durante el chequeo. [v0.38.0]
- [x] Ampliar `restore-recovery-preview` para reportar `artifact-status=verified/rejected/not-checked` y mostrar hashes cuando la validación pasa. [v0.38.0]
- [x] Conservar las transacciones y todos los archivos; la vista previa no realiza transiciones ni altera datos. [v0.38.0]
- [x] Añadir tests para artefactos válidos en cada estado no terminal, backup ausente, preparado corrupto, estados terminales y conservación byte a byte. [v0.38.0]
- [x] Extender CI para comprobar la revalidación y el nuevo resultado del comando. [v0.38.0]
- [x] En PLANNED, preparar snapshot/preparado/backup válidos y comprobar `artifact-status=verified` con sus tres SHA-256. [v0.38.0]
- [x] Repetir tras autorizar READY_TO_APPLY y confirmar que vuelve a validar los mismos artefactos. [v0.38.0]
- [x] En una copia de prueba, probar estados APPLYING y ROLLBACK_REQUIRED con archivos válidos; deben verificarse los artefactos, pero APPLYING debe continuar clasificado como ambiguo. [v0.38.0]
- [x] Retirar el `.nbk` de un estado READY_TO_APPLY; la vista previa debe informar `artifact-status=rejected` sin cambiar el estado ni el journal. [v0.38.0]
- [x] Corromper una copia del `.ncr` y repetir; debe rechazar el conjunto, conservar el chunk vivo y no modificar el source ni el journal. [v0.38.0]
- [x] Repetir la vista previa con todo válido; los hashes de source, prepared y backup deben coincidir y todos los bytes de los archivos deben permanecer idénticos. [v0.38.0]

**Límite de 0.38.0:** confirma integridad de los tres artefactos NBT vinculados a una transacción no terminal, pero no deserializa el chunk, no inspecciona POI ni regiones de entidades y no permite decidir si un APPLYING puede reanudarse con seguridad. No aplica restauración ni rollback.


### Fase 4 — Decodificación NBT nativa de Minecraft para recuperación (0.39.0)

- [x] Cerrar las cinco pruebas manuales de 0.38.0 después de la confirmación del usuario. [v0.39.0]
- [x] Añadir PlanetChunkRestoreNativeNbtValidator con `NbtIo.readCompressed(InputStream)` de Minecraft 1.20.1. [v0.39.0]
- [x] Ejecutar primero el parser acotado de 128 MiB y profundidad 64; solo después invocar el parser NBT nativo. [v0.39.0]
- [x] Validar con el decoder nativo las coordenadas, DataVersion, Status, sections y block_entities de source, prepared y backup durante recovery preview. [v0.39.0]
- [x] Mantener la decodificación fuera del acceso a mundo, sin crear ProtoChunk, sin invocar ChunkSerializer.deserialize y sin tocar POI. [v0.39.0]
- [x] Informar `minecraft-native-nbt=verified` y el recuento de payloads decodificados en el comando. [v0.39.0]
- [x] Añadir tests de decodificación válida, coordenadas incorrectas, DataVersion incorrecto, gzip inválido e integración de los tres artefactos. [v0.39.0]
- [x] Incorporar el Minecraft mapped compileClasspath al runtime de JUnit para ejecutar el decoder nativo en tests. [v0.39.0]
- [x] Extender CI para verificar la clase nativa, el uso de NbtIo, el mensaje y las pruebas. [v0.39.0]
- [ ] En una transacción PLANNED, ejecutar `/ncs storage restore-recovery-preview`; debe mostrar `artifact-status=verified`, `minecraft-native-nbt=verified` y `3/3`.
- [ ] Autorizar la misma transacción a READY_TO_APPLY y repetir; debe conservar UUID/estado y mostrar la verificación nativa 3/3.
- [ ] En una copia de prueba, corromper el gzip del snapshot source o del preparado; la vista previa debe rechazarlo y no cambiar journal ni chunk.
- [ ] En una copia de prueba, comprobar que un DataVersion que no coincide con el journal se rechaza, sin modificar ninguno de los cuatro archivos.
- [ ] Repetir la consulta con los tres payloads válidos y comparar sus SHA-256 y el journal antes/después; todos deben permanecer idénticos.

**Límite de 0.39.0:** el parser NBT nativo de Minecraft acepta los tres payloads de chunk separados, pero el mod no llama a `ChunkSerializer.deserialize`, no crea un `ProtoChunk`, no registra POI, no modifica chunks vivos ni escribe archivos de región vanilla. Esta fase valida decodificación NBT; no demuestra todavía que un chunk pueda aplicarse de forma segura.
