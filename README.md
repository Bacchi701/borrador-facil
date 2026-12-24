# Borrador Fácil

Limpia la galería del teléfono deslizando: a la derecha se conserva, a la izquierda se marca para borrar.
Lo marcado se revisa junto y va a la papelera de Android, que lo guarda unos 30 días.

- Android 11 o superior. Kotlin y Jetpack Compose.
- Sin internet, sin anuncios y sin telemetría. Solo pide permiso para ver fotos y videos.
- Recuerda lo ya revisado: se puede cerrar y seguir otro día.

La estructura y el porqué de cada decisión están en [ARQUITECTURA.md](ARQUITECTURA.md).

## Compilar y probar

`local.properties` debe tener la ruta del SDK (`sdk.dir=...`).

```powershell
.\gradlew.bat :core:test :app:testDebugUnitTest :app:lintDebug
.\gradlew.bat :app:assembleRelease
```

| Variante | Para qué | Firma |
|---|---|---|
| `debug` | Desarrollar | Depuración |
| `benchmark` | Medir: igual que `release`, con R8 | Depuración |
| `release` | Publicar | Sin firmar: falta crear la clave propia |

## Medir y renovar el Baseline Profile

1. Instala `:app` y `:macrobenchmark` en su variante `benchmark`, abre la app y permite el acceso a las
   fotos. El acceso limitado basta.
2. Deja al menos dos fotos sin revisar. El recorrido no decide sobre ninguna.
3. Ejecuta la clase que quieras:

```powershell
adb shell am instrument -w -e class com.borradorfacil.macrobenchmark.StartupBenchmark -e androidx.benchmark.suppressErrors LOW-BATTERY,UNLOCKED com.borradorfacil.macrobenchmark/androidx.test.runner.AndroidJUnitRunner
```

Para `BaselineProfileGenerator`, instala antes la app compilada con `-PsinR8`: R8 renombra las clases y el perfil
no serviría. El resultado queda en `/sdcard/Android/media/com.borradorfacil.macrobenchmark/`; cópialo a
`app/src/main/baseline-prof.txt` y vuelve a compilar sin esa opción.
