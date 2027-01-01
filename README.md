# Java Runtime Companion

**0.5.0+mc26.3** · Minecraft Java 26.3 · Fabric · Java 25 · Cliente y servidor

[Descargar 0.5.0](https://github.com/Aterradores/java-runtime-companion/releases/tag/v0.5.0) · [Comandos](#comandos) · [Contrato SPI](#contrato-spi) · [Incidencias](https://github.com/Aterradores/java-runtime-companion/issues)

Mod Fabric de diagnóstico para **Minecraft 26.3 y HotSpot 25**. Mide los tiempos de cuadro y tick, relaciona los tirones con señales de la JVM y publica una vista de presión para otros mods. El identificador es `java_runtime_companion` y el paquete base es `dev.javaruntime`.

## Instalación y combinación recomendada

1. Usa Java 25, [Fabric Loader](https://fabricmc.net/use/installer/) 0.20.1 o posterior y [Fabric API](https://modrinth.com/mod/fabric-api) para Minecraft 26.3.
2. Cierra el juego o servidor y sustituye la versión anterior por `java-runtime-companion-0.5.0+mc26.3.jar` en `mods/`. Los archivos `-api.jar` y `-sources.jar` son para desarrollo.
3. Entra en un mundo y ejecuta `/jrt report`. En una consola de servidor, usa `jrt report`.

**Si juegas en un cliente Intel con Sodium y Vulkan**, te recomendamos [Sodium Intel Companion Alpha.25](https://github.com/Aterradores/sodium-intel-companion). Ambos mods se comunican mediante un SPI opcional. Java Runtime Companion informa de la presión de la JVM y el cliente puede aplazar una comprobación secundaria de ahorro de GPU durante un cuadro. En servidor dedicado instala únicamente Java Runtime Companion y sus dependencias.

[Resultados y límites del ensayo conjunto](https://github.com/Aterradores/sodium-intel-companion/blob/main/PHASE-6.md) · [Descargar Sodium Intel Companion Alpha.25](https://github.com/Aterradores/sodium-intel-companion/releases/tag/v0.5.2-alpha.25)

## Compilar e instalar

Usa un **JDK 25 completo** con `javac`. Si el sistema solo tiene un JRE, apunta `JAVA_HOME` al JDK. Desde la raíz del proyecto ejecuta

```bash
./gradlew build test
```

El wrapper usa Gradle 9.8.2. El proyecto fija Loom 1.19.7, Fabric Loader 0.20.1 y Fabric API 0.168.0+26.3. Usa el plugin `net.fabricmc.fabric-loom` para las clases oficiales de Minecraft sin ofuscación, sin Yarn ni una tarea de remapeo. [Contexto de Fabric sobre los nombres oficiales](https://fabricmc.net/2026/03/14/261.html).

| Archivo en `build/libs` | Uso |
| --- | --- |
| `java-runtime-companion-0.5.0+mc26.3.jar` | Instalar en `mods/` junto a Fabric API para 26.3 y Loader ≥0.20.1. |
| `java-runtime-companion-0.5.0+mc26.3-api.jar` | Dependencia `compileOnly` para adaptadores opcionales. Mantener fuera de `mods/`. |
| `java-runtime-companion-0.5.0+mc26.3-sources.jar` | Navegación por el código fuente. |

El mismo JAR funciona en el cliente y el dedicado. No requiere que el otro extremo lo instale. No requiere Sodium, Iris, Sodium Intel Companion, JFR, opciones experimentales ni privilegios del sistema.

## Trabajadores de Minecraft

El archivo `config/java-runtime-companion.json` se crea al iniciar Fabric si aún no existe. La configuración se decide antes de aplicar los mixins y requiere reiniciar el juego. El control de prioridad es independiente del paralelismo y sigue apagado. Estos son los valores iniciales.

```json
{
  "background_worker_pacing": false,
  "laptop_15w": false,
  "background_parallelism": "auto",
  "etf_block_names": true,
  "emf_empty_children": true
}
```

### Paralelismo del grupo de fondo

`background_parallelism` acepta `"auto"`, `0`, `3`, `4` o `5`. El valor ausente en un archivo anterior equivale a `"auto"`. Se conservan las demás opciones del usuario.

- Con detección automática, JRT limita a tres el paralelismo en un cliente de cuatro núcleos físicos, ocho procesadores disponibles y límite sostenido Intel de hasta 15 W. Se lee el límite de potencia a largo plazo en `/sys/class/powercap/intel-rapl:0/` una vez durante el arranque. Si la lectura no está disponible se respeta el valor del juego.
- `0` desactiva el límite de JRT. Un número de 3 a 5 permite seleccionar un techo en equipos de hasta cuatro núcleos físicos. `laptop_15w=true` permite seleccionar el perfil manualmente sin detección automática. Nunca se amplía un grupo más pequeño ni se edita el límite eléctrico.
- Una opción de arranque `-Dmax.bg.threads` tiene prioridad sobre el techo de JRT. Si el jugador activa por separado el cambio de prioridad, su interruptor conserva su efecto.
- `BackgroundParallelismMixin` ajusta el valor de `Util.maxAllowedExecutorThreads()` únicamente dentro de la creación de `Main`. Minecraft conserva su fábrica y sus colas. El grupo se comparte con otras tareas del cliente, incluida la carga de recursos y el juego multijugador. El número efectivo se comprueba en `/jrt report` o en el registro de inicio. Es el paralelismo objetivo de ForkJoinPool, que puede gestionar hilos de compensación.
- La [comparativa de trabajadores](WORKERS.md) encontró menos tirones con tres durante la exploración. La carga inicial de terreno puede ser menor. Para priorizar esa carga se puede elegir cuatro o volver al valor de Minecraft con cero.

### Prioridad opcional del servidor integrado

- `background_worker_pacing` habilita el ajuste en clientes con un servidor integrado y hasta cuatro núcleos físicos detectados. Se cuentan pares de procesador físico y núcleo de `/proc/cpuinfo`. Una topología desconocida deja el ajuste inactivo.
- `laptop_15w` permite elegir manualmente el perfil de bajo consumo aunque la topología supere el límite o sea desconocida. El cambio de prioridad requiere activar también `background_worker_pacing`.
- El plugin `StabilityPlugin.shouldApplyMixin` omite `BackgroundWorkerMixin` y `BackgroundParallelismMixin` si Fabric detecta `c2me` o `servercore`. El ajuste no se instala en dedicado. Los diagnósticos siguen disponibles. La integración no sustituye tareas de Lithium ni modifica sus clases.
- Las opciones de prioridad y de perfil manual deben ser booleanas. Un archivo ilegible o un campo conocido inválido desactiva el ajuste y deja intacto el archivo. Las opciones desconocidas se ignoran.

En 26.3, `Util.makeExecutor("Main")` construye el grupo de `Util.backgroundExecutor()`. El mixin de cliente observa el retorno de la fábrica de hilos y conserva referencias débiles. La decisión se aplica en el daemon de telemetría después de un cuadro de más de 45 ms iniciado el mundo. Se reutiliza la ventana reciente de cinco segundos. Los trabajadores con prioridad normal pasan a `Thread.MIN_PRIORITY + 1`. Al expirar la ventana se restauran en la siguiente evaluación del monitor o al detenerse el mundo. Un trabajador cuya prioridad cambió externamente se deja intacto. La política opera sobre trabajadores del grupo compartido y no clasifica cada tarea encolada.

El mod conserva el ritmo de ticks, la serialización, los archivos de región y los ejecutores de E/S. La prioridad de JVM y la prioridad efectiva del sistema son medidas distintas. El contador de reducciones indica cambios comprobados con `Thread.getPriority()`. No acredita ahorro de CPU ni de energía.

`/jrt report` incluye el estado de la política y las reducciones, restauraciones y fallos acumulados. Para `sync-chunk-writes` se consulta `MinecraftServer.forceSynchronousWrites()` al iniciar el mundo. El integrado usa la opción del cliente y el dedicado usa su propiedad de servidor. Si está activa se advierte de la posible espera de E/S sin cambiarla.

### Reutilización temporal en G1

La versión 0.5.0 reutiliza en `PalettedContainer.pack` hasta dos arreglos de índices por hilo `Worker-Main-` del cliente. Uno tiene 4.096 elementos y el otro 64. El único dato retenido entre llamadas son enteros. La operación original conserva la adquisición y liberación del contenedor, la construcción de `SimpleBitStorage` y el flujo de palabras de 64 bits. El espacio se libera en `finally` incluso si el códec falla. La reentrada, el almacenamiento personalizado y los tamaños inesperados conservan la implementación de Minecraft.

El mixin queda desactivado en servidor dedicado y con Lithium, C2ME, ServerCore o una configuración inválida. Se puede desactivar al arrancar con `-Djrt.disable_palette_workspace=true`. Para una comprobación puntual, `-Djrt.verify_pack=true` repite la conversión original, comprueba los índices y la identidad de cada elemento de la paleta y escribe los contadores al cerrar el cliente. Este modo duplica trabajo y debe quedar desactivado al medir rendimiento. La optimización no cambia los parámetros de la JVM, el formato de disco, el orden de escritura ni la cadencia de ticks.

### Integración de entidades con el conjunto de Patrix

Al iniciar el cliente, `StabilityPlugin` comprueba las versiones exactas de Continuity 3.0.1+26.3, Entity Texture Features 7.2.11 y Entity Model Features 3.3.17. Los dos ajustes se aplican a este conjunto de mods, con independencia del nombre del pack. Se pueden desactivar por separado en el JSON. Si faltan las claves se usan los valores iniciales. `/jrt report` indica qué integraciones se seleccionaron. El dedicado no carga los mixins de entidades.

- `etf_block_names` simplifica la eliminación del prefijo `minecraft:` en la regla de bloque de ETF. Se conserva la expresión regular de ETF cuando la coincidencia aparece dentro de otro nombre. No se cambia la selección de variante, el estado de render ni el tratamiento de emisiones.
- `emf_empty_children` utiliza el iterador vacío compartido de Java al recorrer hojas con una vista vacía de valores de `HashMap`. Consulta el mapa actual en cada visita. Las ramas con hijos, las vistas personalizadas y las animaciones siguen la ruta de EMF.
- `-Djrt.verify_entity_paths=true` activa solo para diagnóstico la comparación con los resultados originales y los contadores de cierre. Aumenta el trabajo del cliente. Para medir rendimiento, omitir el argumento y reiniciar.

### Consultas de recursos

El perfil Patrix 32x de 120 s registró 112 consultas dentro de ocho llamadas a `ETFTextureVariator.of`, con 16 repeticiones. En las pilas de CPU del render se identificó una muestra de búsqueda de recurso. No se confirmó una tormenta sostenida de ETF #523. El JAR no intercepta `ResourceManager` ni incluye una caché de recursos. `LookupScopeContractTest` conserva exclusivamente en las pruebas el contrato de 256 entradas, los aciertos negativos, el aislamiento por instancia y llamada, y la limpieza tras excepciones. Continuity conserva su comportamiento.

## Comandos

| Comando | Resultado |
| --- | --- |
| `/jrt report` | Versión de Java, GC, memoria, CPU, mods, CodeCache, MSPT, p99, estado, consumidores, pérdidas y los últimos 20 tirones por fecha. |
| `/jrt export-args` | Escribe o reemplaza `config/java-runtime-companion/recommended.args` en la instancia correspondiente. Confirma el resultado en chat o consola. |
| `/jrt-server report` y `/jrt-server export-args` | Alias del dedicado para elegir la JVM remota si el cliente también ofrece `/jrt`. |

En el cliente, los comandos locales se registran al entrar en un mundo. El integrado comparte el monitor de esa JVM. El dedicado exige `Commands.LEVEL_ADMINS` o consola, donde se omite la barra inicial. La exportación se ejecuta fuera del hilo del juego y envía la respuesta al hilo de origen.

Para usar el archivo en un script de servidor, inicia Java desde la carpeta de la instancia, por ejemplo

```bash
java @config/java-runtime-companion/recommended.args -jar fabric-server-launch.jar nogui
```

En Prism Launcher configura en la instancia la memoria inicial y máxima indicadas por `-Xms` y `-Xmx`. Copia el resto de opciones en los argumentos Java y sustituye las opciones equivalentes. Evita activar dos recolectores o duplicar parámetros de memoria. Los cambios requieren reinicio. El mod solo lee las opciones de HotSpot y no edita el launcher ni el sistema.

### Criterios del asesor

- Lee `MaxHeapSize`, `ReservedCodeCacheSize`, el origen de `SoftMaxHeapSize` y el recolector mediante `HotSpotDiagnosticMXBean`. Obtiene la RAM visible para la JVM y los procesadores disponibles mediante `OperatingSystemMXBean`. En Linux cuenta pares únicos de socket y núcleo de `/proc/cpuinfo`. Si la topología no está disponible muestra `n/d`.
- El techo heurístico para Xmx en MiB es `floor((RAM_MiB - 600 - mods × 3.5) / 1.28)`. El inventario incluye los módulos que declara Loader. Se limita el máximo al menor entre el actual y el techo. Sin dato de RAM se conserva el máximo. Con un techo no positivo se rechaza la exportación. Xms se limita al máximo y a 1536 MiB en cliente o 2048 MiB en dedicado. La fórmula no garantiza el RSS.
- Con shaders activos según `iris.properties` o paquetes de archivo seleccionados en `options.txt`, una reserva inferior a 384 MiB se eleva como mínimo a 512 MiB. El inventario se toma al inicializar. Si un segmento supera el 80 % se recomienda ampliar la reserva un 50 %, hasta 2048 MiB, sin reducir una reserva previa mayor.
- G1 de Java 25 ignora `SoftMaxHeapSize`. Se avisa si se configuró explícitamente. Para ZGC generacional se sugiere comparar G1 si el máximo es menor de 8 GiB o se detectan hasta cuatro núcleos físicos. Se conserva ZGC en equipos que superan ambos límites y no se añade `ZGenerational`. [Evolución de ZGC en OpenJDK](https://openjdk.org/jeps/490).
- La salida propone parámetros para una JVM futura. Es una hipótesis para comparar en la misma escena. Los valores no predicen FPS ni garantizan que un recolector sea mejor.

## Arquitectura y concurrencia

| Entorno | Entrada | Responsabilidad |
| --- | --- | --- |
| Común | `JavaRuntimeCompanion` en `main` | Inventario, monitor, registro SPI y eventos de inicio y fin de tick de cualquier servidor. |
| Cliente | `RuntimeClient` en `client` | Comandos locales, sonda de cuadros y cierre del monitor al salir del cliente. |
| Dedicado | `RuntimeServer` en `server` | Comandos administrativos y cierre cuando se detiene el servidor. |

Loom separa `src/main` de `src/client`. Solo el cliente carga los mixins de nivel `JAVA_25`. `@ModifyArg` en `Minecraft.renderFrame(Z)V` observa el argumento primitivo de `DebugScreenOverlay.logFrameDuration(J)V` y devuelve su valor intacto. Cada paso cierra el cuadro anterior y abre el siguiente. La primera marca prepara el reloj. Se incluyen menús, carga, límites de FPS y esperas entre cuadros. El servidor usa `ServerTickEvents`. Al cerrar un mundo se reinicia la media móvil del servidor sin detener el monitor del cliente.

### Del productor al agregador

1. Cada productor toma `System.nanoTime()` y `ThreadMXBean.getCurrentThreadCpuTime()` sobre su propio hilo. Si el reloj de CPU no está disponible se informa como desconocido. Un cuadro es tirón si dura **más de 45 ms**. Un tick lo es si dura **más de 60 ms**. No se altera el tick, el guardado de chunks ni la política de GC.
2. Cada hilo publica primitivos en su propia cola SPSC. La de cuadros tiene 8192 plazas y la de ticks 1024. Hay una cola de 256 para GC con los emisores JMX serializados únicamente entre sí. Cada `HitchRingBuffer` usa columnas `long[]`, `int[]`, `byte[]`, capacidad potencia de dos, cursores con `VarHandle.setRelease/getAcquire` y relleno por herencia de ocho `long` entre cursores. La cola llena rechaza la muestra nueva y registra la pérdida. Nunca espera por espacio.
3. El daemon `JRT telemetry`, de prioridad mínima, despierta cada segundo y por tirón, GC, reinicio de mundo o cola llena. Publica p99 por rango superior de hasta 300 cuadros y MSPT de hasta 100 ticks, en microsegundos. El p99 se calcula sobre una copia reutilizable. A 1 Hz lee el máximo de ocupación de los tres segmentos de CodeHeap. Si se desactiva la segmentación admite el pool `Code Cache`.
4. El listener de `NotificationEmitter` decodifica `GarbageCollectionNotificationInfo` y conserva solo el fin y la duración. [GcInfo](https://docs.oracle.com/en/java/javase/25/docs/api/jdk.management/com/sun/management/GcInfo.html) expresa tiempos en milisegundos desde el arranque de la JVM. Se alinean con el reloj monotónico mediante `RuntimeMXBean.getUptime()`. Se descartan colectores de ciclos concurrentes identificados por nombre. La precisión es de milisegundos y una notificación JMX no equivale necesariamente a una pausa STW exacta. Una pausa de duración cero no acredita solape.
5. El agregador compara intervalos semiabiertos por diferencias de tiempos resistentes al desbordamiento. Conserva 256 intervalos de GC y revisa los 20 tirones recientes si una notificación llega tarde. El historial mezcla las dos colas por tiempo de fin. Solo los comandos formatean este historial.

El objetivo de cero asignaciones se aplica, tras el calentamiento, a las marcas de cuadro y tick, la cola, la clasificación y las lecturas del SPI. La inicialización, JMX, el sondeo de los pools, los comandos y la escritura pueden asignar memoria. Las pruebas miden bytes del hilo productor y del lector, no de toda la JVM.

## Contrato SPI

El proveedor resuelve una sola vez `FabricLoader.getInstance().getEntrypointContainers("java-runtime-companion:spi", RuntimeCompanionSpi.class)` en `main`. Cada adaptador recibe la misma instancia estable del snapshot y conserva la referencia. Un error al inicializar un adaptador se registra y no desconecta a los demás. No hay llamadas al consumidor en cada cuadro. La vinculación ocurre antes de que necesariamente exista un dispositivo gráfico.

En el proyecto consumidor coloca el JAR de API en `libs/` y decláralo solo para compilación

```groovy
dependencies {
    compileOnly files('libs/java-runtime-companion-0.5.0+mc26.3-api.jar')
}
```

Añade la entrada a las ya existentes en el `fabric.mod.json` del consumidor. Evita incluir la API dentro de su JAR o declarar una dependencia obligatoria.

```json
{
  "entrypoints": {
    "java-runtime-companion:spi": ["example.render.RuntimeAdapter"]
  }
}
```

Mantén el valor por defecto en una clase ajena a la API opcional. El código de render puede consultar `Pressure.budget.getAsInt()` incluso cuando el proveedor no está instalado.

```java
package example.render;

import java.util.function.IntSupplier;

public final class Pressure {
    public static volatile IntSupplier budget = () -> 0;
}
```

Solo el adaptador opcional importa la API. La referencia de método se crea una vez al conectar.

```java
package example.render;

import dev.javaruntime.api.RuntimeCompanionSpi;
import dev.javaruntime.api.RuntimePressureSnapshot;

public final class RuntimeAdapter implements RuntimeCompanionSpi {
    @Override
    public void onRuntimeReady(RuntimePressureSnapshot view) {
        Pressure.budget = view::hitchBudgetState;
    }
}
```

### Lectura en O(1)

La vista es final, con campos primitivos privados `volatile`. Un único publicador escribe por monitor. El consumidor solo recibe la vista.

| Getter | Semántica |
| --- | --- |
| `gcSequence()` | Cero al inicio. Impar durante la escritura, par después de publicar el par de GC. |
| `lastGcPauseNs()` y `lastGcTimestampNs()` | Duración y fin del último GC en nanosegundos monotónicos. |
| `codeCachePressurePct()` | Porcentaje entero del segmento más ocupado, o −1 si no hay datos. |
| `serverTickMsptMicros()`, `clientFrameP99Micros()` | Cero sin muestras. El p99 de cliente permanece en cero en dedicado. |
| `hitchBudgetState()` | 0 nominal. 1 elevado con algún tirón en 5 s o CodeCache ≥85 %. 2 crítico con tres o más tirones en 5 s, un tirón de al menos el doble del umbral o CodeCache ≥95 %. |
| `dominantCauseMask()` | Máscara del tirón de mayor duración en los últimos 5 s. Si no hay tirones recientes se refleja la presión de CodeCache. |

Para leer un par coherente de GC, prueba una vez y conserva el par válido anterior si el escritor está activo. Esto acota el coste sin reintentos ni objetos auxiliares.

```java
long seq = view.gcSequence();
long pause = view.lastGcPauseNs();
long end = view.lastGcTimestampNs();
if (seq != 0 && view.isGcStable(seq)) {
    cachedPauseNs = pause;
    cachedEndNs = end;
}
```

Cada otro getter es independiente. El seqlock no proporciona una transacción del snapshot completo. Para calcular antigüedad usa `System.nanoTime() - cachedEndNs`.

| Bit | Señal |
| --- | --- |
| 1 · `GC` | Intersección temporal positiva con un intervalo de GC observado. |
| 2 · `SAFEPOINT` | Reservado. Este MVP no tiene una fuente independiente de safepoints y no deduce este bit del GC. |
| 4 · `CPU_SAT` | El hilo consumió ≥85 % del intervalo en CPU. No mide la saturación global del procesador. |
| 8 · `IO_WAIT` | El hilo consumió <50 % del intervalo en CPU. Puede reflejar bloqueo, GPU, planificación o E/S. |
| 16 · `JIT_CODE_CACHE` | Ocupación ≥85 % en la lectura de CodeCache disponible al clasificar. |

Varias señales pueden coincidir. Una máscara cero expresa falta de evidencia suficiente. El SPI no ordena reducir calidad, alterar el tick ni cambiar flags de la JVM.

## Verificación

`./gradlew test` ejecuta JUnit 5 en modo headless sin lanzar Minecraft. Comprueba el contenido de los JAR, un millón de transferencias SPSC con vuelta del cursor, contrapresión, seqlock concurrente, asignaciones con `ThreadMXBean`, ventanas móviles, GC tardío, límites de clasificación, desbordamiento temporal, daemon, topología, detección de packs y perfiles de 4 núcleos/8 GiB y 8 núcleos/16 GiB. También cubre los límites de la política por CPU y entorno, el plugin de compatibilidad, la restauración de prioridades y el contrato experimental de consultas. El informe queda en `build/reports/tests/test/index.html`.

En la validación manual de la versión 0.1.0 se cargó el JAR en Fabric con una extensión de prueba que consumió el SPI y ejecutó ambos comandos en un mundo integrado, también con Sodium 0.9.4 y Sodium Intel Companion Alpha.22 instalados. El adaptador de prueba no se distribuye. En dedicado se comprobó el arranque con `--initSettings`, con y sin consumidor, y la construcción del árbol de comandos sin clases de cliente. No se aceptó la EULA ni se ejecutó una sesión de juego en un servidor dedicado.

## Licencia

Java Runtime Companion y su API se distribuyen bajo la [licencia MIT](LICENSE). El Gradle Wrapper conserva su [licencia Apache 2.0](GRADLE-WRAPPER-LICENSE.txt).
