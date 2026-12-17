# Microscopio Electrónica

App Android (tablet, horizontal) para usar un microscopio digital USB (UVC) en el banco de electrónica:
vista en vivo con zoom, medición calibrada (distancia, ángulo, círculo, rectángulo, notas), peine de paso
para integrados, grilla/cruz, filtros de inspección, foto con escala y video, galería con comparación
antes/después, y herramientas (código de colores, SMD, capacitores, calculadoras).

Guía de uso: [entregable/GUIA.md](entregable/GUIA.md)

## Compilar
Requiere JDK 17+ y el SDK de Android (plataforma 34). Crear `local.properties` con `sdk.dir=...`.

```bash
gradle :app:assembleRelease
```

Tests (incluye capturas de pantalla con Robolectric en `app/build/shots`):

```bash
gradle :app:testDebugUnitTest
```

Usa una copia parcheada de [UVCAndroid](https://github.com/shiyinghan/UVCAndroid) (Apache 2.0)
para el acceso USB, en `uvccamera/`: descarta los cuadros dañados por pérdida de paquetes USB
en vez de mostrarlos cortados. Detalle en [uvccamera/PARCHE.md](uvccamera/PARCHE.md).
Compilarla requiere el NDK 26.1.10909125.
