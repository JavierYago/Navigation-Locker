# Navigation Locker

App Android que bloquea las apps que distraen (WhatsApp, Instagram…) cuando detecta que vas en coche.
Llamadas, música por Bluetooth, navegación y emergencias siguen funcionando.

> Estado: versión 0.1.0, en desarrollo. Probada en uso real por su autor; no está en Google Play.

## Cómo funciona

| Pieza | Archivo | Consumo |
|---|---|---|
| Detección de vehículo (sensor de actividad de Android) | `detection/ActivityTransitions.kt` | Prácticamente nulo: el GPS está apagado |
| Confirmación por velocidad (GPS, máx. 3 min) y fin de trayecto | `detection/DrivingMonitorService.kt` | Solo durante un trayecto |
| ¿Móvil conectado al coche? = conductor | `detection/CarDevices.kt` | Nulo (Android avisa) |
| Bloqueo de apps | `block/BlockerAccessibilityService.kt` | Nulo (solo reacciona a eventos) |
| Pantalla "Estás conduciendo" | `block/BlockOverlay.kt` | — |
| Reto de pasajero (dos manos + códigos) | `block/PassengerChallenge.kt` | — |
| Aprobación desde el móvil del pasajero (QR) | `block/PassengerApproval.kt`, `ui/QrScanActivity.kt` | Solo al escanear |
| Silenciar notificaciones de apps bloqueadas | `block/NotificationGuardService.kt` | Nulo (solo reacciona a eventos) |

Umbrales ajustables (velocidad, tiempos) al principio de `DrivingMonitorService.kt`.

## Privacidad

- Sin servidor ni cuentas: todo ocurre en el móvil y no se envía ningún dato fuera.
- El servicio de accesibilidad solo escucha qué app pasa a primer plano
  (`canRetrieveWindowContent=false`): no lee el contenido de la pantalla.
- La cámara solo se usa para leer el QR de aprobación de otro móvil; no se guardan imágenes.
- La ubicación solo se activa para confirmar velocidad durante un trayecto.

## Tecnologías

Kotlin, Jetpack Compose (Material 3), Android SDK 26–35, Play Services Location
(Activity Recognition + ubicación fusionada), CameraX, ML Kit (códigos de barras) y ZXing.

## Compilar e instalar

Requiere JDK 17 y Android SDK (compileSdk 35).

```powershell
.\gradlew.bat assembleDebug
```

El APK queda en `app/build/outputs/apk/debug/app-debug.apk`. Con el móvil conectado por USB
(con depuración USB activada):

```powershell
& "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" install -r app\build\outputs\apk\debug\app-debug.apk
```

Tests unitarios:

```powershell
.\gradlew.bat testDebugUnitTest
```

## Probar sin coche

1. Abre la app y completa la tarjeta **Configuración** (todos los ✓).
   En Android 13+, para activar la accesibilidad en una app instalada fuera de Play Store:
   Ajustes > Apps > Navigation Locker > ⋮ > *Permitir ajustes restringidos*.
2. Pulsa **Simular conducción (prueba)** y abre WhatsApp: debe aparecer la pantalla de bloqueo.
3. Prueba **Soy pasajero** y el reto. Vuelve a la app y pulsa **Terminar simulación**.

## Limitaciones conocidas

- La detección depende del sensor de actividad de Android y del Bluetooth del coche;
  puede variar según fabricante y versión de Android.
- Al no estar en Google Play, la instalación es manual (APK) y Android pide
  permitir ajustes restringidos para la accesibilidad.
- Es una ayuda para no distraerse, no un sistema de seguridad certificado:
  no sustituye la atención del conductor.

## Pendiente (siguientes versiones)

- Comprobación opcional con cámara (dirección del cinturón).

## Licencia

MIT. Ver [LICENSE](LICENSE).
