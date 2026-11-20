# Navigation Locker

App Android que bloquea las apps que distraen (WhatsApp, Instagram…) cuando detecta que vas en coche.
Llamadas, música por Bluetooth, navegación y emergencias siguen funcionando.

## Cómo funciona

| Pieza | Archivo | Consumo |
|---|---|---|
| Detección de vehículo (sensor de actividad de Android) | `detection/ActivityTransitions.kt` | Prácticamente nulo: el GPS está apagado |
| Confirmación por velocidad (GPS, máx. 3 min) y fin de trayecto | `detection/DrivingMonitorService.kt` | Solo durante un trayecto |
| ¿Móvil conectado al coche? = conductor | `detection/CarDevices.kt` | Nulo (Android avisa) |
| Bloqueo de apps | `block/BlockerAccessibilityService.kt` | Nulo (solo reacciona a eventos) |
| Pantalla "Estás conduciendo" | `block/BlockActivity.kt` | — |
| Reto de pasajero (dos manos + códigos) | `block/PassengerChallenge.kt` | — |

Umbrales ajustables (velocidad, tiempos) al principio de `DrivingMonitorService.kt`.

## Compilar e instalar

```powershell
.\gradlew.bat assembleDebug
```

El APK queda en `app/build/outputs/apk/debug/app-debug.apk`. Con el móvil conectado por USB
(con depuración USB activada):

```powershell
& "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" install -r app\build\outputs\apk\debug\app-debug.apk
```

## Probar sin coche

1. Abre la app y completa la tarjeta **Configuración** (todos los ✓).
   En Android 13+, para activar la accesibilidad en una app instalada fuera de Play Store:
   Ajustes > Apps > Navigation Locker > ⋮ > *Permitir ajustes restringidos*.
2. Pulsa **Simular conducción (prueba)** y abre WhatsApp: debe aparecer la pantalla de bloqueo.
3. Prueba **Soy pasajero** y el reto. Vuelve a la app y pulsa **Terminar simulación**.

## Pendiente (siguientes versiones)

- Desbloqueo aprobado desde el móvil del pasajero (QR).
- Ocultar o silenciar las notificaciones de apps bloqueadas (ahora se puede responder desde la barra de notificaciones).
- Comprobación opcional con cámara (dirección del cinturón).
