# Trabajadores del servidor integrado

Prueba histórica de la Fase 3 con un Intel Core i5-8250U de cuatro núcleos y ocho hilos, UHD 620, Patrix 32x y MakeUp Bajo. Se compararon dos recorridos de 120 segundos por configuración en el mismo equipo. Los resultados describen ese recorrido y esas versiones anteriores.

| Trabajadores | FPS medios | 1 % Low (FPS) | p99 (ms) | Cuadros >45 ms | Chunks medios | Recepciones |
|:--|--:|--:|--:|--:|--:|--:|
| 7 (control) | 35,90 | 14,01 | 59,46 | 152,5 | 652,4 | 1901,0 |
| 3 | 36,74 | 19,22 | 44,88 | 44,5 | 640,4 | 1879,5 |
| 4 | 36,40 | 17,09 | 49,64 | 90,0 | 641,6 | 1890,5 |
| 5 | 36,37 | 16,03 | 54,64 | 113,5 | 647,7 | 1910,0 |

Con tres trabajadores se observaron menos tirones durante la exploración y menos chunks cargados de media que con siete. Es posible dejar el paralelismo en manos de Minecraft con `background_parallelism: 0` en la configuración JSON. Consulta el [formato de configuración](README.md#trabajadores-de-minecraft) antes de cambiarlo.
