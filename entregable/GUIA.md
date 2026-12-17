# Microscopio Electrónica: guía rápida

## Instalar
1. Pasá `MicroscopioElectronica.apk` a la tablet (descarga, WhatsApp, cable o Drive).
2. Abrilo. Si Android avisa de "orígenes desconocidos", permití instalar desde esa app.
3. Cerrá DLScope u otra app de cámara antes de usarla.

## Conectar el microscopio
- Enchufalo con un adaptador **OTG**. Android pregunta si querés abrir "Microscopio Electrónica": marcá **Usar siempre** y aceptá. Si la app no lo ve:
  - Tocá **Dispositivos USB** en la pantalla de inicio: muestra lo que ve Android y te deja elegir el microscopio a mano.
  - En algunas tablets hay que activar **OTG** en Ajustes.
  - Si la imagen se corta o aparecen franjas rosas/verdes: en **Cámara** elegí una resolución **MJPEG** (las YUYV tienen ⚠). **Datos técnicos** muestra qué formatos ofrece el microscopio. También ayuda bajar un poco la ruedita de las luces LED (consumen corriente del USB) o probar otro adaptador OTG.
  - Abajo a la derecha se ve la resolución y los cuadros por segundo reales (ej. "1280×720 · 30 fps"). Si los fps bajan mucho o la imagen se traba, bajá la resolución en **Cámara** o probá un hub USB con alimentación.

## Lo básico
| Querés… | Hacé… |
|---|---|
| Acercar | Pellizcá la imagen o usá **+ / −**. Con doble toque vas a 3× |
| Mover la vista | Arrastrá con un dedo (herramienta **Mover**) o con dos dedos (cualquier herramienta) |
| Ver la placa del otro lado | **Espejo** y **Rotar 90°** |
| Mirar tranquilo | **Congelar** frena la imagen y se puede medir sobre ella |
| Guardar | **FOTO** (verde). Si hay mediciones, se guarda la foto anotada y también la original |
| Filmar | **Video**. En *Vista* podés activar el audio para ir comentando |

## Medir de verdad (calibración)
Calibrar es decirle a la app cuánto mide algo que ya conocés. En la app está todo explicado con dibujos en **❓ Ayuda › Calibrar paso a paso** (también desde el botón "¿Cómo calibro?" del cuadro de calibración).

1. **Enfocá y no muevas más el microscopio.** Cada altura tiene su propia escala.
2. Tocá **Calibrar** y trazá una línea del centro de la primera pata al centro de la última, por ejemplo los 7 contactos de datos de un conector SATA. Con zoom queda más precisa, y los extremos se pueden arrastrar.
3. En **Medida real** poné la distancia entre **dos patas vecinas** (SATA o SOIC: 1,27 mm; DIP: 2,54 mm).
4. En **Cantidad de pasos** poné los **espacios** entre la primera y la última pata: de la 1 a la 7 son **6**. El cuadro muestra la cuenta: *6 pasos × 1,27 mm = 7,62 mm*.
5. Ponele un nombre que te recuerde la altura ("Foco cerca") y **Guardar**.
6. **Comprobá:** medí de una pata a la vecina (tiene que dar cerca de 1,27 mm) o poné el **Peine** en 1,27 mm sobre las patas.

Con una regla: trazá la línea de 0 a 5 mm y poné Medida real 5, pasos 1.

Después ya podés usar **Distancia**, **Ángulo**, **Círculo** (diámetro de pads o agujeros), **Rectángulo** (ancho × alto y área) y **Nota** (para escribir "soldadura fría", "C12", etc.). Los extremos se pueden arrastrar para ajustarlos. **Deshacer** borra la última medición.

## Funciones para electrónica
- **Peine de paso**: dibuja líneas al paso elegido (0,4 a 2,54 mm) para comparar con las patas de un integrado y confirmar el encapsulado. Se mueve arrastrando y gira tomando el círculo rosa.
- **Cruz central** con marcas cada 0,5 mm y **grilla** calibrada.
- **Filtros** (en *Vista*): *Canal verde* y *Alto contraste* ayudan a ver pistas cortadas, puentes de estaño y fisuras.
- **Comparar con referencia**: superpone una foto (por ejemplo de una placa sana) sobre la imagen en vivo, con la transparencia que quieras.
- **Cámara**: brillo, contraste, nitidez, exposición, balance de blancos, foco (si el microscopio los tiene), resolución y antiparpadeo de 50 Hz.
- **Galería**: mantené apretado para elegir fotos. **Comparar 2** las muestra lado a lado (antes/después) con el zoom sincronizado. **Compartir** las manda por WhatsApp o mail.
- **Herramientas**: código de colores de resistencias (y al revés), códigos SMD (103, 4R7, 01C…), códigos de capacitores (104 = 100 nF), resistencia para LED, divisor, ley de Ohm, conversor mm/mil y medidas de encapsulados.

Las fotos y videos quedan en la galería de la tablet, en la carpeta **Microscopio**.
