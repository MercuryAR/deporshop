# DeporShop API — Backend REST

API REST para la tienda de zapatillas deportivas DeporShop, construida con Spring Boot.

## Stack

- Java 17, Spring Boot 4.2 (Spring Framework 7.1, Spring Security 7.2, Hibernate 7.4, Tomcat 11, Jackson 3)
- Spring Security + JWT (`io.jsonwebtoken` 0.13)
- Spring Data JPA + H2 2.5 (en memoria)
- Bean Validation (Jakarta)
- springdoc-openapi 3.3 (Swagger UI)
- Lombok 1.18.48, Maven

## Requisitos

- Java 17 a 25 (la imagen Docker de Render usa Java 17; también se probó con 21 y 25)
- Maven 3.6.3+

## Instalación y ejecución

```bash
cd back
mvn spring-boot:run
```

O compilando el jar:

```bash
mvn clean package
java -jar target/deporshop-api-1.0.0.jar
```

## Tests

```bash
mvn test
```

156 tests: unitarios de servicios (`ProductoService`, `CategoriaService`, `UsuarioService`, `PedidoService`), de `JwtTokenProvider`, `LimiteIntentosAuth` e `IpCliente`, más tests de integración full-stack (`AuthControllerIntegrationTest`, `PedidoControllerIntegrationTest`, `SecurityConfigIntegrationTest`, `LimiteLoginIntegrationTest`, `TokenCuentaIntegrationTest`, `CarritoControllerIntegrationTest`, `StockPedidosIntegrationTest`, `ManejoErroresIntegrationTest`, `ErrorInesperadoIntegrationTest`, `LargoCamposAuthIntegrationTest` — contexto Spring real + MockMvc) que cubren el contrato exacto que consume el frontend.

> Nota de entorno: si corrés en un JDK muy nuevo (25+), Mockito puede fallar al instrumentar clases concretas con el mock maker "inline" por defecto. El repo ya incluye `src/test/resources/mockito-extensions/org.mockito.plugins.MockMaker` forzando el mock maker "subclass", que evita el problema.

## Acceso

- **API**: `http://localhost:8080`
- **Swagger UI**: `http://localhost:8080/swagger-ui/index.html`
- **OpenAPI JSON**: `http://localhost:8080/v3/api-docs`
- **H2 Console**: apagada por defecto. Para usarla en local, arrancar con `H2_CONSOLE_ENABLED=true` (no definirla en Render): `http://localhost:8080/h2-console` (JDBC URL: `jdbc:h2:mem:deporshop`, user `sa`, sin password)

## Autenticación

La API usa JWT stateless. El catálogo (`productos`, `categorias`) es público solo para lectura y el carrito es público; cualquier endpoint que se agregue a futuro sin declarar explícitamente en `SecurityConfig` requiere un token válido.

### `POST /api/auth/register`

```json
{ "nombre": "Juan Perez", "email": "juan@example.com", "password": "secret123" }
```

→ `201 Created`

```json
{
  "token": "eyJhbGciOiJIUzUxMiJ9...",
  "usuario": { "id": 1, "nombre": "Juan Perez", "email": "juan@example.com" }
}
```

Validaciones: `nombre` no vacío y de hasta 255 caracteres, `email` con formato válido y de hasta 255 caracteres, `password` de 6 caracteres a 72 bytes en UTF-8 (el límite de BCrypt: 72 letras sin acentos, menos con acentos o símbolos). Fuera de esos límites o con email duplicado → `400`.

### `POST /api/auth/login`

```json
{ "email": "juan@example.com", "password": "secret123" }
```

→ `200 OK` con la misma forma que `register`. Credenciales inválidas → `401`, también con una contraseña de más de 72 bytes (que no puede existir; igual se hace la comparación BCrypt completa, así el tiempo de respuesta no cambia, y el intento cuenta para el límite). Email de más de 255 caracteres → `400`.

Tras 5 intentos fallidos en 15 minutos para un mismo email (sin distinguir mayúsculas), ese email queda bloqueado 15 minutos: cualquier login responde `429 Too Many Requests` con `Retry-After: <segundos>` y `{ "status": 429, "error": "Demasiados intentos. Esperá unos minutos y volvé a intentar." }`, aunque la contraseña sea correcta y exista o no la cuenta. Un login correcto antes del bloqueo limpia el contador. Los contadores están en memoria y se pierden al reiniciar; un bloqueo vigente no se pierde aunque se llene el mapa (como máximo 50.000 claves por contador: al llenarse se liberan las vencidas y, si no hay, las claves nuevas reciben `429`). Con un email inexistente la API igual compara contra un hash bcrypt ficticio, así que el tiempo de respuesta no revela si la cuenta existe.

**Riesgo aceptado:** como el bloqueo es por email, cualquiera que conozca el email de otra persona puede bloquearle el login durante 15 minutos con 5 intentos fallidos (y repetirlo). Para la demo se prefiere esto a permitir adivinar contraseñas sin tope; con el límite por IP no se resuelve, porque el bloqueo del email aplica desde cualquier IP.

**Riesgo aceptado:** si la memoria de contadores se llena de intentos recientes (`app.auth.limite.max-entradas`, 50.000 por defecto), los emails que no tienen contador reciben `429` hasta que se libere alguno, como máximo 15 minutos: durante ese tiempo nadie nuevo puede iniciar sesión, aunque los tokens ya emitidos y el registro siguen funcionando. Se prefiere fallar cerrado a desalojar un bloqueo vigente. Como cada intento pasa por bcrypt, llenarla exige unos 55 intentos por segundo sostenidos durante 15 minutos, algo que la instancia gratis de Render no alcanza; con varios núcleos sí sería posible, y conviene sumar un límite por IP confiable.

El límite por IP (20 intentos de login, contando también los correctos, y 10 registros cada 15 minutos) está apagado por defecto porque detrás del proxy de Render la API no ve la IP real del cliente de forma confiable. Se habilita con `LOGIN_LIMIT_BY_IP=true` y, si hace falta, `CLIENT_IP_HEADER=<cabecera>` (una que el proxy siempre sobrescriba; nunca un `X-Forwarded-For` que el cliente pueda mandar). Valores en `app.auth.limite.*` de `application.properties`.

### Requests autenticados

```
Authorization: Bearer <token>
```

El token expira a las 24hs (`jwt.expiration-ms` en `application.properties`), firmado con HS512, subject = email del usuario y claim `uid` con el identificador aleatorio de la cuenta. Solo vale para la cuenta que lo emitió: si esa cuenta ya no existe (por ejemplo tras un redeploy, que vacía la base) o el `uid` no coincide, las rutas protegidas responden `401`, aunque alguien haya vuelto a registrar el mismo email. Sin token responden `403`.

## Endpoints

### Categorías

| Método | Ruta | Descripción |
|---|---|---|
| GET | `/api/categorias` | Listar todas |
| GET | `/api/categorias/{id}` | Obtener una |
| POST | `/api/categorias` | Crear (cerrado: responde `403`) |
| PUT | `/api/categorias/{id}` | Actualizar (cerrado: responde `403`) |
| DELETE | `/api/categorias/{id}` | Eliminar (cerrado: responde `403`) |

### Productos

| Método | Ruta | Descripción |
|---|---|---|
| GET | `/api/productos` | Listar todos (soporta `?categoriaId=` y `?buscar=`) |
| GET | `/api/productos/{id}` | Obtener uno |
| GET | `/api/productos/categoria/{categoriaId}` | Filtrar por categoría |
| GET | `/api/productos/buscar/{termino}` | Buscar por nombre |
| POST | `/api/productos` | Crear (cerrado: responde `403`) |
| PUT | `/api/productos/{id}` | Actualizar (cerrado: responde `403`) |
| DELETE | `/api/productos/{id}` | Eliminar (cerrado: responde `403`) |

### Carrito (por sesión)

| Método | Ruta | Descripción |
|---|---|---|
| GET | `/api/carrito` | Obtener carrito actual |
| POST | `/api/carrito/agregar?productoId=&cantidad=` | Agregar producto |
| DELETE | `/api/carrito/eliminar/{productoId}` | Eliminar producto |
| PUT | `/api/carrito/actualizar/{productoId}?cantidad=` | Actualizar cantidad |
| DELETE | `/api/carrito/limpiar` | Vaciar carrito |
| GET | `/api/carrito/total` | Total del carrito |

`cantidad` tiene que ser un entero entre 1 y 99 (tope por producto). Fuera de rango, con decimales o con texto → `400`. Si lo acumulado en el carrito supera el stock del producto o el tope de 99 → `409` con un mensaje para el usuario, por ejemplo `{ "status": 409, "error": "No hay stock suficiente de «Trail Blazer»: quedan 3 unidades." }`; el carrito queda como estaba. En `actualizar`, el stock solo se valida al subir: bajar siempre se permite, aunque siga por encima del stock (si no, el usuario quedaría trabado cuando el stock baja por otros pedidos). Cada ítem del carrito trae `stockDisponible` (stock actual del producto) para que el front marque los que lo superan. `cantidad=0` quita el producto (igual que antes) y un producto que no está en el carrito no cambia nada. Producto inexistente → `404`. El carrito no reserva stock: el control definitivo es al crear el pedido.

### Pedidos (requiere JWT)

| Método | Ruta | Descripción |
|---|---|---|
| POST | `/api/pedidos` | Crea un pedido a partir de `{ items: [{ productoId, cantidad }] }` |
| GET | `/api/pedidos/mis-pedidos` | Historial del usuario autenticado, más reciente primero |
| GET | `/api/pedidos/{id}` | Un pedido puntual — `403` si no es del usuario autenticado |

El precio de cada item **se recalcula siempre en el servidor** a partir del `Producto` actual (nunca se usa el precio que mande el cliente). El endpoint no depende del carrito de sesión: el frontend manda los items desde su propio estado (Zustand + localStorage), porque el carrito de sesión HTTP no persiste de forma confiable en una SPA cross-origin. Carrito vacío/sin items → `400`. Producto inexistente → `404`.

**Stock.** Cada `cantidad` tiene que ser un entero entre 1 y 99 y un pedido admite hasta 50 ítems (si no, `400` con `fieldErrors`). Los ítems repetidos del mismo producto se suman en una sola línea (la suma también tiene tope de 99). Si hay stock para todo, se descuenta en la misma transacción que guarda el pedido (`201`). Si algún producto no alcanza, se rechaza el pedido entero con `409` y no se descuenta nada: `{ "status": 409, "error": "No hay stock suficiente de «Gorra»: queda 1 unidad." }` (o `"«Gorra» está sin stock."`). Cada producto se descuenta con un `UPDATE ... SET stock = stock - ? WHERE id = ? AND stock >= ?`, así dos pedidos simultáneos no pueden vender la misma unidad. El catálogo es de solo lectura por la API: el stock solo baja con pedidos y vuelve a los valores de `DataLoader` en cada reinicio o redeploy.

## Manejo de errores

Todas las respuestas de error siguen esta forma (`exception/GlobalExceptionHandler.java`):

```json
{ "status": 400, "error": "mensaje", "timestamp": "2026-07-31T19:51:02" }
```

Los errores de validación (`@Valid`) además incluyen `fieldErrors` con el detalle por campo.

| Código | Cuándo |
|---|---|
| `400` | Datos inválidos: cantidad fuera de 1–99, no entera, con texto o como texto en el JSON (`"2"`), parámetro faltante, JSON mal formado, email ya registrado |
| `401` | Credenciales inválidas en el login, o token rechazado (firma, vencimiento o cuenta que ya no existe) en una ruta protegida |
| `403` | Ruta protegida sin token (también una ruta inexistente sin token), pedido de otro usuario, escritura del catálogo, consola H2 apagada |
| `404` | Producto, pedido o usuario inexistente; ruta inexistente a la que se llega con permiso (`"El recurso solicitado no existe."`) |
| `405` | Ruta existente con otro método, por ejemplo `GET /api/carrito/agregar` o `GET /api/pedidos` con token. Trae la cabecera `Allow` con los métodos válidos |
| `409` | Sin stock suficiente (carrito o pedido) o tope de 99 unidades superado sumando lo que ya hay en el carrito; pedidos simultáneos que no se pudieron confirmar |
| `415` | Cuerpo con un `Content-Type` que no es JSON. Trae la cabecera `Accept` |
| `429` | Demasiados intentos de login o registro (con `Retry-After`) |
| `500` | Error inesperado del servidor: `"Ocurrió un error inesperado. Intentá de nuevo."` |

Los mensajes de error son para el usuario: no repiten valores que mandó el cliente (ids, rutas, tipos de contenido) ni detalles internos (nombres de clases, SQL, trazas). Un error inesperado se registra completo solo en el log del servidor. Las rutas protegidas sin token siguen respondiendo `403` aunque no existan, para no revelar qué rutas hay.

## Base de datos

H2 en memoria (`spring.jpa.hibernate.ddl-auto=create-drop`). Los datos se recrean en cada arranque con 3 categorías y 6 productos de ejemplo (`config/DataLoader.java`, precios en ARS) y **se pierden al reiniciar o redeployar** — incluyendo usuarios registrados y pedidos. Un JWT emitido antes de un restart deja de servir: la cuenta que lo emitió ya no existe, así que las rutas protegidas responden `401` y hay que volver a registrarse. Un registro nuevo con el mismo email es otra cuenta y el token viejo tampoco sirve para ella. Para producción real, cambiar a una base persistente (PostgreSQL, MySQL) en `application.properties`.

## Notas

- CORS: orígenes permitidos configurables vía `CORS_ALLOWED_ORIGINS` (variable de entorno, coma-separada), default `http://localhost:5173,http://localhost:3000`. Ver `app.cors.allowed-origins` en `application.properties` y `SecurityConfig`.
- `LOGIN_LIMIT_BY_IP` / `CLIENT_IP_HEADER`: límite de intentos por IP, apagado por defecto (ver Autenticación).
- `JWT_SECRET` también es variable de entorno (con default solo para dev local — no reusar ese default si el repo es público).
- `spring.jpa.open-in-view=false`: no queda una sesión de base abierta mientras se arma la respuesta. Lo que la respuesta necesita se carga en el servicio (los pedidos traen usuario e ítems con `@EntityGraph`).
- No hay usuario en memoria de Spring Security (`UserDetailsServiceAutoConfiguration` excluida): la autenticación es solo por JWT y el log de arranque ya no imprime una contraseña generada.
- Docker: la imagen corre la API con el usuario sin privilegios `deporshop` (uid 10001); el puerto sigue saliendo de `PORT`.
- Los campos `precio`, `stock`, etc. en `Producto`/`Categoria` tienen validación `@Positive`/`@NotBlank`.
