# web_api_minio

Microservicio ASP.NET Core para administrar buckets y objetos en MinIO, incluyendo la carga, descarga, listado y eliminación de archivos.

## Índice

- [✨ Características](#caracteristicas)
- [🛠️ Tecnologías](#tecnologias)
- [📋 Prerrequisitos](#prerrequisitos)
- [📦 Dependencias](#dependencias)
- [📁 Estructura del Proyecto](#estructura-del-proyecto)
- [📞 Contacto](#contacto)

---

<a id="caracteristicas"></a>
## ✨ Características

- Versión del proyecto: **1.0.1**.
- Crea, lista y elimina buckets de MinIO; lista los objetos contenidos en un bucket.
- Sube, descarga y elimina objetos.
- Crea el bucket si no existe al subir un objeto y reemplaza el objeto si ya existe.
- Redimensiona imágenes que superan 1200 píxeles de ancho o 600 de alto, usando el modo `Max` y codificación JPEG.
- Protege las operaciones con autenticación Bearer y políticas basadas en los scopes declarados por la aplicación.
- Publica documentación OpenAPI/Swagger en entorno de desarrollo.
- Configura CORS a partir de los orígenes permitidos en la configuración; la aplicación falla al iniciar si la lista está vacía.
- No se identifican entidades de base de datos utilizadas por los flujos descritos; el almacenamiento de buckets y objetos se realiza en MinIO.

### Arquitectura

El diagrama refleja las dependencias entre los controladores, servicios, adaptador de MinIO y sistemas externos. Los números en las relaciones indican el orden general del flujo.

```mermaid
classDiagram
namespace Exposicion {
  class Program
  class Startup
  class BucketController
  class ObjectController
}
namespace Negocio {
  class IBucketService
  class IObjectService
  class BucketService
  class ObjectService
}
namespace AccesoADatos {
  class IFileManager
  class FileManager
}
namespace Externos {
  class MinIO
  class IdP
}
Program --> Startup : 1 inicia host
Startup --> BucketController : 2 configura rutas y seguridad
Startup --> ObjectController : 2 configura rutas y seguridad
Startup --> IBucketService : 3 registra servicio
Startup --> IObjectService : 3 registra servicio
Startup --> IFileManager : 3 registra adaptador
BucketController --> IBucketService : 1 solicita operaciones de buckets
IBucketService --> BucketService : 2 implementa
BucketService --> IFileManager : 3 obtiene cliente
IFileManager --> FileManager : 4 implementa
FileManager --> MinIO : 5 construye cliente
ObjectController --> IObjectService : 1 solicita operaciones de objetos
IObjectService --> ObjectService : 2 implementa
ObjectService --> IFileManager : 3 obtiene cliente
Startup --> IdP : 4 configura validacion Bearer
```

### Flujo de datos y clasificación

1. La API recibe una operación de bucket u objeto y aplica autenticación y autorización.
2. El controlador valida los datos de entrada que comprueba explícitamente el código.
3. El servicio obtiene el cliente MinIO mediante `FileManager`.
4. Para cargas, el servicio comprueba el bucket y lo crea si no existe.
5. Clasifica el contenido a partir del `contentType`: imagen (`image/`), audio (`audio`), PDF (`application/pdf`) u otro archivo.
6. Si es una imagen que excede los límites indicados, intenta redimensionarla; si no reconoce su formato o ocurre un error de procesamiento, continúa con el archivo original.
7. El servicio ejecuta la operación en MinIO y el controlador devuelve el resultado HTTP correspondiente.

| Tipo de procesamiento | Criterio observado | Comportamiento |
|---|---|---|
| Imagen | `contentType` comienza con `image/` | Se intenta cargar y, si excede 1200 × 600, se redimensiona con `ResizeMode.Max` y se codifica como JPEG. |
| Audio | `contentType` comienza con `audio` | Se almacena como objeto; se identifica como audio en el mensaje de resultado. |
| PDF | `contentType` comienza con `application/pdf` | Se almacena como objeto; se identifica como PDF en el mensaje de resultado. |
| Otro archivo | No coincide con los criterios anteriores | Se almacena como objeto y se identifica como archivo. |

### Orquestación de funcionalidades

```mermaid
flowchart TD
  A[Solicitud autenticada] --> B{Operación}
  B --> C[Administrar buckets]
  B --> D[Administrar objetos]
  C --> C1[Crear bucket]
  C --> C2[Listar buckets]
  C --> C3[Listar objetos]
  C --> C4[Eliminar bucket]
  D --> D1[Subir objeto]
  D --> D2[Descargar objeto]
  D --> D3[Eliminar objeto]
  D1 --> E{Tipo MIME}
  E --> F[Imagen con posible redimensionado]
  E --> G[Audio PDF u otro archivo]
  C1 --> H[MinIO]
  C2 --> H
  C3 --> H
  C4 --> H
  F --> H
  G --> H
  D2 --> H
  D3 --> H
  I[Proveedor de identidad] --> A
  classDef api fill:#dbeafe,stroke:#2563eb,color:#111827
  classDef logic fill:#dcfce7,stroke:#16a34a,color:#111827
  classDef external fill:#fef3c7,stroke:#d97706,color:#111827
  class A,B api
  class C,D,C1,C2,C3,C4,D1,D2,D3,E,F,G logic
  class H,I external
```

### Modelo conceptual de almacenamiento

Este diagrama representa la relación bucket-objeto que usa el almacenamiento MinIO; no afirma que exista una base de datos relacional en el proyecto.

```mermaid
erDiagram
  BUCKET {
    string nombre
    datetime fecha_creacion
  }
  OBJECT {
    string clave
    datetime fecha_modificacion
    string tipo_contenido
  }
  BUCKET ||--o{ OBJECT : contiene
```

### Especificaciones funcionales y errores

- **Autenticación:** Bearer JWT. Se validan emisor, vigencia y clave de firma; la validación de audiencia está deshabilitada.
- **Autorización:** las políticas exigen estos scopes:
  - Crear bucket: `minio-bucket-create.write`.
  - Listar buckets: `minio-bucket-list.read`.
  - Listar objetos: `minio-bucket-list-objects.read`.
  - Eliminar bucket: `minio-bucket-delete.write`.
  - Subir objeto: `minio-object-upload.write`.
  - Descargar objeto: `minio-object-download.read`.
  - Eliminar objeto: `minio-object-delete.write`.
- **Carga:** se responde `400` si el archivo falta o tiene longitud cero; se responde `500` ante fallos de carga.
- **Descarga:** un resultado fallido del servicio se devuelve como `404`; las excepciones capturadas por el controlador se devuelven como `500`.
- **Eliminación de objetos:** los fallos y excepciones se devuelven como `500`.
- **Buckets:** los resultados fallidos de crear, listar objetos o eliminar buckets se devuelven como `409`.
- **Listado de buckets:** el servicio captura excepciones y devuelve `null`; el controlador responde con `200` y ese resultado.
- **Procesamiento de imágenes:** un formato no reconocido se registra como advertencia y se almacena el archivo original. Otros errores de procesamiento de imagen se registran y también continúan con el original.
- **Resiliencia:** no se encontraron configuraciones de caché, reintentos, circuit breaker o timeouts explícitos en los archivos revisados.

### Procesos principales

#### Operaciones de buckets y listado de objetos

```mermaid
sequenceDiagram
autonumber
participant Cli as Cliente
participant API as API
participant Auth as Auth
participant Bkt as BktSvc
participant Mgr as FileMgr
participant MinIO as MinIO
Cli->>API: Solicita operación con token
API->>Auth: Valida identidad y scope
Auth-->>API: Autorización
alt Crear bucket
  API->>Bkt: CreateBucket nombre
  Bkt->>Mgr: GetMinio
  Mgr-->>Bkt: Cliente MinIO
  Bkt->>MinIO: Comprueba existencia
  MinIO-->>Bkt: Estado del bucket
  alt No existe
    Bkt->>MinIO: Crea bucket
    MinIO-->>Bkt: Resultado
  else Ya existe
    Bkt-->>API: Resultado fallido
  end
  Bkt-->>API: Resultado de creación
else Listar buckets
  API->>Bkt: ListBuckets
  Bkt->>Mgr: GetMinio
  Mgr-->>Bkt: Cliente MinIO
  Bkt->>MinIO: Lista buckets
  MinIO-->>Bkt: Buckets
  Bkt-->>API: Lista de buckets
else Listar objetos
  API->>Bkt: ListObjects nombre
  Bkt->>Mgr: GetMinio
  Mgr-->>Bkt: Cliente MinIO
  Bkt->>MinIO: Comprueba bucket y lista objetos
  MinIO-->>Bkt: Objetos
  Bkt-->>API: Resultado de listado
else Eliminar bucket
  API->>Bkt: DeleteBucket nombre
  Bkt->>Mgr: GetMinio
  Mgr-->>Bkt: Cliente MinIO
  Bkt->>MinIO: Comprueba bucket y lo elimina
  MinIO-->>Bkt: Resultado
  Bkt-->>API: Resultado de eliminación
end
API-->>Cli: Respuesta HTTP
```

#### Carga, descarga y eliminación de objetos

```mermaid
sequenceDiagram
autonumber
participant Cli as Cliente
participant API as API
participant Auth as Auth
participant Obj as ObjSvc
participant Mgr as FileMgr
participant MinIO as MinIO
Cli->>API: Solicita operación con token
API->>Auth: Valida identidad y scope
Auth-->>API: Autorización
alt Subir objeto
  API->>Obj: Upload nombre bucket tipo archivo
  Obj->>Mgr: GetMinio
  Mgr-->>Obj: Cliente MinIO
  Obj->>MinIO: Comprueba bucket
  MinIO-->>Obj: Estado del bucket
  opt El bucket no existe
    Obj->>MinIO: Crea bucket
    MinIO-->>Obj: Resultado
  end
  Obj->>Obj: Clasifica y procesa contenido
  Obj->>MinIO: Almacena o reemplaza objeto
  MinIO-->>Obj: Resultado de carga
  Obj-->>API: Resultado
else Descargar objeto
  API->>Obj: GetObject bucket nombre
  Obj->>Mgr: GetMinio
  Mgr-->>Obj: Cliente MinIO
  Obj->>MinIO: Comprueba bucket y obtiene objeto
  MinIO-->>Obj: Datos y tipo de contenido
  Obj-->>API: Datos o resultado fallido
else Eliminar objeto
  API->>Obj: DeleteObject bucket nombre
  Obj->>Mgr: GetMinio
  Mgr-->>Obj: Cliente MinIO
  Obj->>MinIO: Comprueba bucket y elimina objeto
  MinIO-->>Obj: Resultado
  Obj-->>API: Resultado de eliminación
end
API-->>Cli: Respuesta HTTP
```

#### Camino feliz detallado: carga de imagen

```mermaid
sequenceDiagram
autonumber
participant Cli as Cliente
participant API as API
participant Auth as Auth
participant Obj as ObjSvc
participant Mgr as FileMgr
participant MinIO as MinIO
Cli->>API: Envía imagen, bucket, nombre, tipo y token
API->>Auth: Valida token y scope de carga
Auth-->>API: Autorización concedida
API->>API: Comprueba que el archivo no esté vacío
API->>Obj: UploadObjectAsync
Obj->>Mgr: GetMinio
Mgr-->>Obj: Cliente MinIO
Obj->>MinIO: Comprueba si existe el bucket
MinIO-->>Obj: Estado del bucket
opt El bucket no existe
  Obj->>MinIO: Crea bucket
  MinIO-->>Obj: Bucket creado
end
Obj->>Obj: Lee el archivo en memoria
Obj->>Obj: Comprueba tipo image/
alt Imagen excede 1200 de ancho o 600 de alto
  Obj->>Obj: Redimensiona con modo Max y codifica JPEG
else Imagen dentro del límite
  Obj->>Obj: Conserva los bytes originales
end
Note over Obj,MinIO: Si el formato no se reconoce o falla el procesamiento, el servicio conserva el archivo original.
Obj->>MinIO: Guarda el objeto con su tipo de contenido
MinIO-->>Obj: Carga completada
Obj-->>API: Resultado exitoso
API-->>Cli: 200 con confirmación
```

### Happy path simplificado

1. El cliente envía la solicitud autenticada y el archivo.
2. La API verifica autorización y que el archivo tenga contenido.
3. El servicio confirma o crea el bucket y procesa la imagen si corresponde.
4. MinIO almacena el objeto y la API confirma la operación.

No se observa una caché en este flujo. Tampoco se encontraron políticas explícitas de reintento, circuit breaker o timeout.

### Estados de una solicitud

```mermaid
stateDiagram-v2
  [*] --> Iniciada
  Iniciada : Solicitud recibida
  Validando : Validacion de entrada
  Autorizando : Autenticacion y scope
  Procesando : Operacion en servicio
  Completada : Respuesta exitosa
  Error400 : Archivo invalido
  Error401 : Token no valido
  Error403 : Scope insuficiente
  Error404 : Objeto no encontrado
  Error409 : Operacion de bucket fallida
  Error500 : Error de servidor
  Iniciada --> Validando : solicitud recibida
  Validando --> Error400 : archivo vacio
  Validando --> Autorizando : entrada aceptada
  Autorizando --> Error401 : token rechazado
  Autorizando --> Error403 : scope rechazado
  Autorizando --> Procesando : scope aceptado
  Procesando --> Completada : operacion exitosa
  Procesando --> Error404 : objeto no encontrado
  Procesando --> Error409 : error de bucket
  Procesando --> Error500 : excepcion o error de objeto
  Completada --> [*]
  Error400 --> [*]
  Error401 --> [*]
  Error403 --> [*]
  Error404 --> [*]
  Error409 --> [*]
  Error500 --> [*]
```

---

<a id="tecnologias"></a>
## 🛠️ Tecnologías

- **C# y .NET 8**: lenguaje y framework objetivo declarados por el proyecto.
- **ASP.NET Core Web API**: controladores y configuración del host.
- **MinIO .NET SDK**: acceso a buckets y objetos.
- **JWT Bearer**: autenticación y validación de tokens.
- **Swagger/OpenAPI**: documentación de API habilitada en desarrollo.
- **SixLabors ImageSharp**: lectura y redimensionado de imágenes.
- **Docker**: el proyecto incluye una definición de imagen multi-stage.
- **xUnit, Moq y Coverlet**: referencias del proyecto de pruebas.

---

<a id="prerrequisitos"></a>
## 📋 Prerrequisitos

- SDK de **.NET 8** para compilar el proyecto y ejecutar sus pruebas.
- Un servicio **MinIO** accesible con credenciales configuradas para la aplicación.
- Un emisor de tokens compatible con la configuración de autenticación Bearer de la aplicación.
- Configurar los valores requeridos por las secciones `minio`, `Wso2is` y `Cors:AllowedOrigins`. No se incluyen valores de configuración en este documento.
- **Docker** solo si se desea construir y ejecutar la imagen de contenedor incluida.

---

<a id="dependencias"></a>
## 📦 Dependencias

Las versiones corresponden a las referencias de los archivos de proyecto. El proyecto no declara licencias para estos paquetes; por ello se indican como no especificadas aquí. Las seis últimas referencias pertenecen al proyecto de pruebas.

| Dependencia | Versión | Licencia | Propósito |
|---|---:|---|---|
| EntityFramework | 6.4.4 | No especificada en el proyecto | Referencia de Entity Framework 6. |
| Microsoft.AspNetCore.Authentication.JwtBearer | 8.0.33 | No especificada en el proyecto | Autenticación Bearer JWT. |
| Microsoft.EntityFrameworkCore | 8.0.33 | No especificada en el proyecto | Entity Framework Core. |
| Microsoft.EntityFrameworkCore.SqlServer | 8.0.33 | No especificada en el proyecto | Proveedor de SQL Server para Entity Framework Core. |
| Microsoft.EntityFrameworkCore.Tools | 8.0.33 | No especificada en el proyecto | Herramientas de Entity Framework Core. |
| Microsoft.VisualStudio.Azure.Containers.Tools.Targets | 1.15.1 | No especificada en el proyecto | Integración de herramientas de contenedor. |
| Minio | 4.0.1 | No especificada en el proyecto | Cliente .NET para almacenamiento MinIO. |
| SixLabors.ImageSharp | 3.1.11 | No especificada en el proyecto | Lectura, transformación y codificación de imágenes. |
| Swashbuckle.AspNetCore | 5.6.3 | No especificada en el proyecto | Generación de documentación Swagger/OpenAPI. |
| Swashbuckle.AspNetCore.Annotations | 6.2.3 | No especificada en el proyecto | Anotaciones Swagger usadas en controladores. |
| System.Drawing.Common | 7.0.0 | No especificada en el proyecto | Dependencia declarada en el proyecto. |
| coverlet.msbuild | 6.0.2 | No especificada en el proyecto | Cobertura de código en pruebas. |
| Microsoft.NET.Test.Sdk | 17.12.0 | No especificada en el proyecto | Infraestructura de ejecución de pruebas .NET. |
| Moq | 4.20.72 | No especificada en el proyecto | Creación de dobles de prueba. |
| xunit | 2.9.2 | No especificada en el proyecto | Framework de pruebas. |
| xunit.runner.visualstudio | 2.8.2 | No especificada en el proyecto | Adaptador de xUnit para Visual Studio. |
| coverlet.collector | 6.0.2 | No especificada en el proyecto | Recolección de cobertura de pruebas. |

---

<a id="estructura-del-proyecto"></a>
## 📁 Estructura del Proyecto

Árbol resumido de directorios y archivos del repositorio. Se omiten artefactos generados y archivos locales de entorno.

```text
.
├── Application
│   ├── Dtos
│   └── Interfaces
├── Controllers
├── devops
├── Infrastructure
│   └── Services
├── Interfaces
├── Properties
├── tests
│   └── web_api_users.Tests
│       ├── Controllers
│       └── Services
├── .github
│   └── workflows
├── appsettings.Development.json
├── appsettings.Production.json
├── appsettings.json
├── Dockerfile
├── Program.cs
├── Startup.cs
├── web_api_users.csproj
└── web_api_users.sln
```

---

<a id="contacto"></a>
## 📞 Contacto

| Rol | Información |
|---|---|
| Cliente | LOASI, usado como nombre alternativo de compañía en el código |
| Service Provider | El Oasis, identificada en la imagen de contenedor publicada |
| Desarrollador | Jhosep Romero |
