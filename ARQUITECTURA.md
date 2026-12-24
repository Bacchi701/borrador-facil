# Arquitectura

## En pocas líneas

- **`:core`**: Kotlin puro, sin Android. La cola, las decisiones, deshacer y el filtro. Se prueba con JUnit.
- **`:app`**: Android. Pantallas (Compose + ViewModel) y datos (MediaStore, SQLite, miniaturas).
- **`:macrobenchmark`**: mide el arranque y genera el Baseline Profile. No llega al teléfono del usuario.

```
:app  ──depende de──▶  :core
 ├── ui/     pantallas y ReviewViewModel
 ├── data/   MediaStoreLibrary, SqliteDecisionStore, BitmapLoader, TrashRequests
 └── AppContainer: crea y comparte los objetos
```

`:core` no puede importar nada de `:app`: si alguien lo intenta, no compila.

## Decisiones

### Deslizar a la izquierda marca; el borrado se confirma en grupo
Desde Android 11, una app solo puede borrar archivos ajenos si el usuario lo acepta en un diálogo del
sistema. Un diálogo por foto rompería el ritmo, así que se marcan y se borran juntas. El permiso especial
`MANAGE_MEDIA` evitaría el diálogo, pero da más poder del imprescindible.

### Papelera, no borrado definitivo
`createTrashRequest` guarda lo borrado unos 30 días. Un gesto equivocado tiene arreglo. El espacio no se
libera hasta que la papelera se vacía, y la app lo dice así.

### Desde Android 11 (API 30)
Es la primera versión con papelera del sistema. Soportar anteriores exigiría otro camino de borrado, definitivo.

### Las decisiones se descartan si cambia la versión de MediaStore
Android puede reconstruir su índice y reutilizar identificadores. Una marca antigua podría señalar otra foto,
así que se prefiere repetir la revisión.

### Borrado en tandas de 500
Una petición viaja por Binder, que tiene un límite de tamaño. Antes de cada tanda se relee la galería, porque
pedir el borrado de un archivo que ya no existe falla entero.

### Pocas dependencias: sin Room, Coil, Media3 ni Hilt
Una tabla de dos columnas cabe en `SQLiteOpenHelper`; `ImageDecoder` y `loadThumbnail` ya reducen imágenes;
`MediaPlayer` reproduce los formatos que graba el teléfono. Si algún video no se reproduce, Media3 es el
siguiente paso.

### Sin permiso de internet
Las fotos no pueden salir del teléfono por esta app.

### La imagen de un video se saca del propio video
La miniatura que guarda Android es pequeña y a pantalla completa se ve borrosa. Queda como respaldo si el
video no se puede leer.

### El perfil se genera sin R8
R8 renombra las clases: el perfil sacado de la versión ofuscada tenía 14 reglas; sin ofuscar, 491. Por eso existe
`-PsinR8`. Lo que se entrega siempre lleva R8.

## Medidas

Motorola Edge 30 Fusion, Android 14, 23 de diciembre de 2026. Versión con R8 y once archivos de prueba o menos.

| | Sin perfil propio | Con perfil propio |
|---|---|---|
| Arranque en frío, mediana de 10 | 251 ms | 250 ms |
| Memoria tras abrir (PSS), 1 muestra | 78 MB | 87 MB |
| Tamaño del APK | 2,0 MB | 2,0 MB |

- El perfil propio no mejora el arranque: las bibliotecas de Compose ya traen el suyo.
- Una sola muestra de memoria no permite decir que haya aumentado.
- El APK de depuración pesa 34 MB; R8 es lo que lo reduce.

## Pendiente

- Probar con una galería real de miles de archivos: la lectura y la memoria solo se midieron con pocos.
- Letra grande del sistema, TalkBack y teléfonos con otras versiones de Android.
- Crear la clave de firma propia antes de publicar.
