# PagoFlex 1.0

## Funcionalidades

### Usuario

- Registro de cuenta, inicio de sesión, cambio de contraseña y recuperación mediante código de seis dígitos enviado por correo.
- Consulta de compromisos por empresa, estado y vencimiento; resumen mensual de importes en CLP.
- Consulta de pagos únicos y planes de cuotas, con detalle de la siguiente cuota pendiente y registro de pagos simulados.
- Historial de pagos y comprobantes individuales, incluidos los pagos por cuota.
- Indicador de cumplimiento, reconocimientos por pagos a tiempo y constancia mensual.
- Creación y seguimiento de reportes e incidencias.
- Edición de perfil, cambio de correo y selección o captura de fotografía.
- Cotizaciones informativas CLP/EUR/USD; los importes operativos se mantienen en CLP.
- Opción de agregar vencimientos al calendario del dispositivo.

### Agente

- Inicio de sesión con interfaz y permisos propios del rol.
- Consulta de reportes, toma de casos, registro de respuestas y resolución.
- Persistencia de los cambios para su posterior consulta por el usuario.
- Cambio obligatorio de contraseña temporal al iniciar sesión por primera vez en una cuenta nueva.

### Administrador

- Gestión de usuarios y empresas.
- Creación de agentes y administradores con credenciales temporales enviadas por correo y cambio obligatorio de contraseña.
- Asignación, consulta, modificación y anulación de compromisos de pago, incluidos planes de cuotas.
- Selección de fechas mediante calendario (DatePicker) y limpieza automática de formularios tras operaciones exitosas.

## Arquitectura

- Android: Kotlin, Jetpack Compose, MVVM, Retrofit y OkHttp.
- Backend independiente: Java 21, Spring Boot, Spring Cloud Gateway, Eureka y comunicación REST entre microservicios.
- Persistencia: seis bases MySQL independientes. No se utiliza SQLite para datos de negocio.
- Autenticación HTTP Basic sobre HTTPS en el entorno de demostración, roles y validación de permisos en el servidor; contraseñas almacenadas con BCrypt en el Backend.
- Versión Android: 1.0 (versionCode 1), minSdk 26, compileSdk y targetSdk 37.

## Microservicios y puertos

| Componente          | Puerto local | Base de datos        |
| ------------------- | -----------: | -------------------- |
| Eureka Server       |         8761 | —                    |
| API Gateway         |         8080 | —                    |
| usuarios-service    |         8081 | pagoflex_usuarios    |
| empresas-service    |         8082 | pagoflex_empresas    |
| compromisos-service |         8083 | pagoflex_compromisos |
| pagos-service       |         8084 | pagoflex_pagos       |
| reportes-service    |         8085 | pagoflex_reportes    |
| archivos-service    |         8086 | pagoflex_archivos    |

## Ejecución en desarrollo

1. Iniciar MySQL (por ejemplo, mediante XAMPP).
2. Abrir el proyecto del Backend en Visual Studio Code e iniciar Eureka, Gateway y los seis microservicios de negocio.
3. Reenviar el puerto 8080 mediante Dev Tunnels y verificar que su URL HTTPS coincida con `BASE_URL` en `app/src/main/java/cl/fintech/pagoflex/data/remote/ApiClient.kt`.
4. Abrir este proyecto en Android Studio, sincronizar Gradle y ejecutar la aplicación en un dispositivo compatible.

El túnel debe estar accesible desde el dispositivo. La URL puede cambiar entre sesiones. Para el envío real de correos de recuperación y credenciales, configurar el servicio de correo del Backend con sus variables y credenciales privadas fuera del repositorio público.

## Cuentas de demostración

| Rol           | Correo                | Clave inicial |
| ------------- | --------------------- | ------------- |
| Usuario       | crojas@correo.ejemplo | PagoFlex123   |
| Agente        | alagos@correo.ejemplo | PagoFlex123   |
| Administrador | admin@correo.ejemplo  | PagoFlex123   |

Estas cuentas son exclusivamente de demostración. Las credenciales de cuentas nuevas se envían al correo configurado en el Backend para la demostración.

## Documentación Swagger

Con los servicios de negocio iniciados, abrir `http://localhost:<puerto>/swagger-ui/index.html` en los puertos 8081 a 8086. La especificación OpenAPI se encuentra en `/v3/api-docs` de cada servicio.

## Pruebas y evidencias

Ejecutar las pruebas unitarias de Android desde la raíz del proyecto en Windows:

```powershell
.\gradlew.bat :app:testDebugUnitTest
```

Las diez pruebas JUnit se distribuyen en cuatro clases de ViewModels: cambio de contraseña (3), edición de perfil (2), recuperación de contraseña (3) y sesión (2). La ejecución del 4 de diciembre de 2026 registró 10 pruebas aprobadas, sin fallos, errores ni omisiones, antes de las correcciones finales del mismo día.

El Backend mantiene sus propias pruebas Maven/JaCoCo. Se registró 381 pruebas, cero errores y 82,40 % de cobertura global de instrucciones. El script `Comprobar-Cobertura-Backend.ps1` y el archivo `Cobertura-Backend-Resultado.csv` se conservan en el repositorio del Backend.
