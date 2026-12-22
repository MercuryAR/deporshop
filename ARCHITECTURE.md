# Arquitectura

Decisiones de diseño detrás de DeporShop. Para instrucciones de instalación ver [README.md](README.md); para el detalle de endpoints, [back/README.md](back/README.md) y [front/README.md](front/README.md).

## Vista general

```
┌─────────────────┐        HTTP/JSON        ┌──────────────────────┐
│  React + TS SPA  │ ───────────────────────▶ │  Spring Boot REST API │
│  (Vite, :5173)   │ ◀─────────────────────── │  (:8080)              │
└─────────────────┘                          └──────────┬───────────┘
                                                          │
                                                          ▼
                                                    H2 (en memoria)
```

No hay server-side rendering ni BFF: el frontend es una SPA pura que habla directo con la API vía `axios`, sin capa intermedia.

## Backend

### Capas: Controller → Service → Repository → Entity

Se mantiene la separación clásica de Spring: los controllers no tienen lógica de negocio (delegan a los services), los services no conocen HTTP, y JPA se limita a los repositories. Esto ya existía en el proyecto original (`ProductoController` → `ProductoService` → `ProductoRepository`); el trabajo de auth siguió el mismo patrón.

### DTOs solo donde hay validación de entrada

Los endpoints de catálogo (`Producto`, `Categoria`) siguen serializando la entidad JPA directamente — es una decisión pragmática, no ideal para una API grande, pero evita over-engineering en un catálogo de solo-lectura mayormente público. Los endpoints de auth sí usan DTOs (`RegisterRequest`, `LoginRequest`, `AuthResponse`, `UsuarioResponse`) porque:
1. Necesitan validación (`@NotBlank`, `@Email`, `@Size`) que no debe vivir en la entidad de persistencia.
2. La entidad `Usuario` tiene un campo `password` (hash BCrypt) que **nunca** debe salir en una respuesta JSON — `UsuarioResponse` lo excluye por construcción en vez de depender de anotaciones de serialización que alguien podría olvidar.

### Autenticación: JWT stateless, no sesiones

- `POST /api/auth/register` y `/login` devuelven un JWT firmado (HS512, 24hs de expiración, subject = email, claim `uid`).
- `JwtAuthenticationFilter` valida el header `Authorization: Bearer <token>` en cada request y puebla el `SecurityContext`.
- **El token queda atado a la cuenta, no solo al email.** Cada `Usuario` tiene un `uid` aleatorio (UUID) que se genera al registrarse y viaja en el claim `uid`. El filtro busca la cuenta por ese `uid` y exige que su email coincida con el subject. Como la base es H2 en memoria, tras un redeploy los ids numéricos vuelven a empezar y el mismo email puede registrarse de nuevo; sin el `uid`, un token emitido antes servía para la cuenta nueva de otra persona. Por eso tampoco alcanza con el id numérico. Un token sin `uid`, con uno que no coincide o de una cuenta que ya no existe se trata como cualquier token inválido: en rutas protegidas responde `401` (`WWW-Authenticate: Bearer error="invalid_token"`); en rutas públicas (catálogo, carrito) se ignora y el request sigue como anónimo. Sin token, las rutas protegidas siguen respondiendo `403`.
- **Límite de intentos** (`LimiteIntentosAuth`). Login: 5 intentos fallidos en 15 minutos por email (normalizado: sin espacios y en minúsculas) bloquean ese email 15 minutos, y se responde `429` con `Retry-After` y un mensaje genérico, exista o no la cuenta. Un login correcto limpia el contador del email. El intento se cuenta antes de comparar la contraseña y en la misma operación que comprueba el bloqueo, así una ráfaga de requests en paralelo no se saltea el tope. Con un email inexistente igual se compara contra un hash bcrypt ficticio, para que el tiempo de respuesta no revele qué emails están registrados. Los contadores están en memoria (la API corre en una sola instancia; se pierden al reiniciar) y cada mapa recuerda como máximo 50.000 claves. Un contador vigente (bloqueado o con fallos dentro de la ventana) nunca se descarta para hacer lugar, porque si no alcanzaría con probar miles de emails inventados para borrar el bloqueo de una cuenta: al llenarse se liberan los vencidos y, si todos siguen vigentes, una clave nueva recibe `429` hasta que venza el primero (falla cerrado). Llenar 50.000 contadores dentro de la ventana exige 50.000 comparaciones bcrypt en 15 minutos, más de lo que procesa la instancia.
- **Límite por IP, apagado por defecto.** En Render la conexión llega desde el proxy, así que `getRemoteAddr()` es la misma IP para todos los visitantes, y `X-Forwarded-For` no es confiable porque el proxy agrega su valor al que mande el cliente en vez de reemplazarlo. Un tope por IP con esos datos sería un tope global que cualquiera podría agotar para bloquear el login de todos. Por eso hoy se limita solo por email. Con `LOGIN_LIMIT_BY_IP=true` se activa un tope de 20 intentos de login y 10 registros cada 15 minutos por IP (un login correcto no descuenta el contador de la IP, así intercalar logins propios no habilita más intentos contra otras cuentas); la IP sale de `getRemoteAddr()` o, si se define `CLIENT_IP_HEADER`, de esa cabecera (por ejemplo `CF-Connecting-IP`, solo si se confirma que el proxy de adelante siempre la sobrescribe).
- `SessionCreationPolicy.STATELESS` — no hay `HttpSession` de por medio, lo que permite escalar horizontalmente sin sticky sessions.
- Se eligió JWT sobre sesiones tradicionales porque el frontend es una SPA separada (otro origen en dev: `:5173` vs `:8080`), y JWT evita la complejidad de compartir cookies de sesión entre orígenes.

**Trade-off explícito**: el catálogo (`/api/productos/**`, `/api/categorias/**`) es público solo para lectura. Las mutaciones (`POST`/`PUT`/`DELETE`) están en los controllers, pero `SecurityConfig` las rechaza con `403` para todos, también con login: no hay modelo de roles y cualquiera puede registrarse, así que pedir solo un JWT no alcanzaría. Para abrirlas hace falta un rol de administrador. El carrito (`/api/carrito/**`) sigue público porque cada visitante opera sobre su propia sesión HTTP.

### Pedidos: el cliente manda los items, el servidor manda los precios

`POST /api/pedidos` no lee del carrito de sesión (`CarritoService`, `@SessionScope`) — recibe los items directamente en el body del request (`{ items: [{ productoId, cantidad }] }`) y **recalcula el precio de cada uno desde el `Producto` real** antes de guardar el pedido. Esto no fue el diseño original: la primera versión sí armaba el pedido a partir del carrito de sesión, pero al probar el flujo completo en un navegador real (frontend en `:5173`, backend en `:8080`, dos orígenes distintos) la cookie de sesión no persistía de forma confiable entre recargas de página — el carrito aparecía vacío después de cualquier navegación completa, aunque el `Set-Cookie` del backend era correcto. En producción (dominios distintos) el problema es peor: cookies cross-site con `SameSite` por default directamente no se envían sin `SameSite=None; Secure`.

En vez de pelear con cookies cross-origin para una operación que involucra dinero, se movió la fuente de verdad al cliente (el `cartStore` de Zustand, persistido en `localStorage`, ya es confiable) y se blindó el servidor para no confiar en los precios que manda ese cliente. Es el patrón más común en APIs REST reales: el front dice *qué* quiere comprar, el back decide *cuánto* cuesta.

### Stock: se valida en el carrito, se descuenta en el pedido

El carrito (sesión HTTP) rechaza cantidades fuera de 1–99 (`400`) y que lo acumulado supere el stock (`409`), pero no reserva unidades: es un aviso temprano para el usuario. Al actualizar, el stock solo se controla si la cantidad sube; bajar siempre se permite, y cada ítem trae `stockDisponible` para que el front marque el que supera el stock. La fuente de verdad es `POST /api/pedidos`, que valida y descuenta todo el pedido en una sola transacción (todo o nada).

Para que dos pedidos simultáneos no vendan la misma unidad, cada producto se descuenta con un UPDATE condicional (`stock = stock - ? WHERE id = ? AND stock >= ?`) y se mira cuántas filas cambió: 1 es que alcanzó, 0 que no, y entonces se lanza `StockInsuficienteException` (`409`) y el rollback repone lo que ya se había descontado de otros productos. Se eligió sobre un bloqueo pesimista (`SELECT ... FOR UPDATE` y luego restar en Java) porque la comprobación y el descuento son una sola sentencia atómica: no hay ventana entre leer y escribir, no depende de que todo código que toque el stock se acuerde de pedir el lock, y funciona igual con varias instancias o con otra base. La fila queda bloqueada solo hasta el commit del pedido. Los productos se descuentan en orden de id para que dos pedidos con varios productos no se bloqueen mutuamente. Los ítems repetidos del mismo producto se suman antes de validar, así no se puede esquivar el control partiendo una cantidad en varias líneas.

El catálogo es de solo lectura por la API (no hay rol de administrador), así que el stock solo baja por pedidos y vuelve a los valores de `DataLoader` cada vez que el servicio se reinicia o se redeploya (H2 en memoria).

### Manejo de errores centralizado

`GlobalExceptionHandler` (`@RestControllerAdvice`) traduce excepciones a una forma de respuesta consistente (`{status, error, timestamp}`, con `fieldErrors` en validaciones) en vez de dejar que cada controller maneje sus propios try/catch. Las excepciones de dominio (`EmailYaRegistradoException`, `CredencialesInvalidasException`, `CantidadInvalidaException` → 400, `StockInsuficienteException` → 409) son tipos propios en vez de `RuntimeException` genérica, para poder mapear cada una a su status HTTP correcto (400 vs 401) sin inspeccionar mensajes de texto. Los errores estándar de Spring MVC responden con su código (404 ruta inexistente, 405 con `Allow`, 415) y cualquier otra excepción es un 500 con un mensaje genérico, registrada completa solo en el log del servidor: ningún mensaje repite valores del cliente ni detalles internos.

## Frontend

### Estado: Zustand, no Redux ni Context API

Tres stores independientes (`productStore`, `cartStore`, `authStore`) en vez de un store monolítico. Zustand se eligió sobre Redux por menos boilerplate (no hay actions/reducers/slices separados) y sobre Context API porque Context re-renderiza todos los consumidores en cada cambio — con tres dominios de estado que cambian a ritmos distintos (productos se filtran seguido, auth casi nunca), stores separados evitan renders innecesarios.

`cartStore` y `authStore` persisten a `localStorage` (carrito y sesión sobreviven a un refresh); `productStore` no persiste — el catálogo se vuelve a pedir en cada carga, que es lo correcto para datos que cambian del lado del servidor. `cartStore` en particular actualiza su estado a partir de la respuesta de cada mutación (agregar/actualizar/eliminar), pero a propósito no hace un fetch de sincronización contra `/api/carrito` en cada carga de página — ese fetch existía en una versión anterior (en `Header` y en la página `Cart`) y terminaba pisando el estado local correcto con un carrito de sesión vacío, por la misma razón de cookies cross-origin que se explica más arriba, en "Pedidos".

### Cliente API: una función tipada por endpoint, no un wrapper genérico

`services/api.ts` expone funciones como `getProductos()`, `addToCart()`, `login()` en vez de un `apiCall(method, url, body)` genérico. Es más código, pero cada función tiene su tipo de retorno explícito (`Promise<Producto[]>`, etc.), así los errores de contrato con el backend se detectan en compilación, no en runtime.

El token JWT se inyecta vía interceptor de request de axios (lee `authStore.getState().token`), así ningún componente tiene que acordarse de mandar el header manualmente.

### Rutas protegidas

`ProtectedRoute` es un wrapper de React Router que chequea `authStore.isAuthenticated` y redirige a `/login` si no hay sesión. Se aplica a `/checkout` y `/perfil` — las únicas dos vistas que necesitan un usuario identificado hoy. Lleva en el estado de navegación la ruta de origen, y el login vuelve a ella (solo rutas internas: empiezan con `/` y no con `//` ni `/\`, sin caracteres de control y del mismo origen según `new URL`; si no, va a `/perfil`).

### Sesión vencida

El token guardado puede dejar de valer sin que el front se entere: vence (24 hs), cambia el secreto o, sobre todo, un redeploy borra la base y la cuenta que lo emitió ya no existe. La API responde `401` en las rutas protegidas, así que:

- Un interceptor de respuesta de axios (`services/api.ts`) trata cualquier `401` de un request que llevó token como sesión vencida, salvo en `/auth/login` y `/auth/register`, donde `401` significa credenciales incorrectas. El token enviado se guarda tal cual en el config del request (`tokenEnviado`), no se lee del header, que axios puede sanear. Llama a `authStore.expirarSesion(token)`, que solo cierra la sesión si ese token sigue siendo el actual: varios `401` simultáneos la cierran una sola vez y una respuesta atrasada no cierra una sesión nueva.
- **Varias pestañas.** Antes de borrar, `expirarSesion` relee `localStorage`: si otra pestaña ya guardó un token distinto (volvió a iniciar sesión), rehidrata y adopta esa sesión en vez de borrarla. Además, con el evento `storage`, un login o un cierre de sesión en otra pestaña se refleja en esta, con el mismo motivo (`motivoCierre` se guarda junto con la sesión: si otra pestaña detectó el vencimiento, esta también muestra el aviso).
- **Reintento solo con la misma cuenta.** Si la sesión adoptada es de la misma cuenta (mismo `uid` y mismo `sub`/email normalizado en el payload del JWT), el request rechazado se reintenta una vez con el token nuevo; es seguro porque la API lo rechazó antes de procesarlo. No se compara el id numérico ni solo el email: tras un redeploy los ids vuelven a empezar y el mismo email puede registrarlo otra persona; el `uid` es aleatorio por cuenta. Si es **otra cuenta**, nunca se reintenta, sea cual sea el método (si no, un pedido podía quedar a nombre de otra persona): la pestaña pasa a mostrar la cuenta nueva y el error vuelve al llamador marcado (`esCambioDeCuenta`). El checkout muestra "Cambió la cuenta con la que estás conectado. Revisá tu pedido y confirmá de nuevo." sin vaciar el carrito, y `/perfil` vuelve a pedir los pedidos con el token nuevo.
- `403` no se trata como sesión vencida: la API lo usa para "sin token" y para mutaciones del catálogo cerradas a todos. Como el estado guardado se corrige al hidratar (ver abajo), con `isAuthenticated` siempre hay token y una ruta protegida no llega a pedir sin él.
- Al quedar sin sesión, `ProtectedRoute` lleva a `/login` con el aviso "Tu sesión venció. Iniciá sesión de nuevo." y la ruta de origen. En una pantalla pública no hay redirección: el header pasa a "Iniciar sesión" y el aviso aparece si después entra a una ruta protegida (en la misma carga de la app).
- Al hidratar `authStore` desde `localStorage` (antes del primer render) se corrige lo guardado: sin token no hay sesión (`{token: null, isAuthenticated: true}` queda sin sesión) y un token cuyo `exp` ya pasó se descarta sin pedir nada, con el aviso de sesión vencida si después entra a una ruta protegida. Lo descartado también se borra de `localStorage`. El `exp` se lee sin verificar la firma (`services/jwt.ts`): es solo para la interfaz, la API sigue decidiendo.
- Con un token vigente según `exp`, la app valida una vez por carga con `GET /api/pedidos/mis-pedidos`, el único endpoint de lectura que exige sesión, sin crear endpoints nuevos. Es un request por carga para usuarios con sesión; en `/perfil` ese mismo pedido ya está en curso y se comparte.
- **El carrito no se toca** al vencer la sesión ni al cerrarla a mano: vive en `localStorage` y no depende de la cuenta, así que el usuario vuelve a iniciar sesión y sigue con su compra.
- El cierre manual ("Cerrar sesión" en `/perfil`) marca el motivo `manual` y `ProtectedRoute` lleva al inicio sin pasar por `/login` ni mostrar el aviso. El motivo no se persiste.

## Decisión pendiente: persistencia

H2 en memoria fue una decisión consciente para desarrollo/demo (cero setup, datos de ejemplo se recargan solos), pero es la limitación más visible del proyecto en producción: **cada redeploy de Render recrea la base vacía** (`ddl-auto=create-drop`), lo que borra todos los usuarios y pedidos existentes. El síntoma concreto, visto en la demo en vivo: un usuario logueado *antes* de un redeploy conserva un JWT con firma válida (la firma no depende de la base), pero la cuenta que lo emitió ya no existe. Antes eso terminaba en `404 Usuario no encontrado` al comprar, y si alguien volvía a registrar ese email el token viejo servía para la cuenta nueva; ahora el token lleva el `uid` aleatorio de la cuenta y la API responde `401` (ver Autenticación). La única forma de notarlo es probando el flujo end-to-end después de cada deploy — no aparece en ningún log de error del build. Migrar a PostgreSQL resolvería esto de raíz: es un cambio directo en `application.properties` (más migraciones con Flyway), pero implica decidir dónde hostear la base.
