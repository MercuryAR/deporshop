# DeporShop — E-commerce Full Stack

Tienda de zapatillas y accesorios deportivos. Proyecto full-stack con backend REST en Spring Boot (Java) y frontend en React + TypeScript, construido como portfolio.

La interfaz tiene un **rediseño UX/UI propio**: primero diseñé un design system completo en Figma y después lo implementé en el frontend, responsivo para mobile, tablet y desktop (ver [Diseño UX/UI](#diseño-uxui)).

**Demo en vivo:** [deporshop-frontend.onrender.com](https://deporshop-frontend.onrender.com) · API: [deporshop-api.onrender.com](https://deporshop-api.onrender.com) · [Swagger](https://deporshop-api.onrender.com/swagger-ui/index.html)

> El backend está en el free tier de Render: si nadie lo usó en un rato, el primer request puede tardar hasta un minuto y medio en despertar (medido: 91 s). Además, la base es H2 en memoria — cada vez que el servicio se redeploya, se borran todos los usuarios y pedidos (ver [Datos de ejemplo](#datos-de-ejemplo)).

## Stack

**Backend**
- Java 17, Spring Boot 3.2
- Spring Security + JWT (autenticación stateless)
- Spring Data JPA + H2 (en memoria)
- Bean Validation, manejo global de excepciones
- Swagger / OpenAPI (springdoc)
- Maven

**Frontend**
- React 19 + TypeScript
- Vite
- Tailwind CSS
- Zustand (estado global: productos, carrito, autenticación)
- React Router
- Axios

**Diseño UX/UI**
- Figma (design system, UI kit y patrones de pantalla)

## Diseño UX/UI

### Antes y después del rediseño

El proyecto evolucionó desde una interfaz funcional hacia una experiencia visual propia, diseñada en Figma e implementada con React y Tailwind CSS.

**Diseño original**

![DeporShop - Página de inicio original](docs/screenshots/original/deporshop-original-inicio.png)

**Rediseño UX/UI - Desktop**

![DeporShop - Página de inicio rediseñada](docs/screenshots/redesign/deporshop-uxui-desktop-inicio.png)

### Diseño responsive

La interfaz se adapta a diferentes tamaños de pantalla, manteniendo la identidad visual y la experiencia de navegación.

| Desktop | Tablet | Mobile |
|:---:|:---:|:---:|
| ![Desktop](docs/screenshots/redesign/deporshop-uxui-desktop-inicio.png) | ![Tablet](docs/screenshots/redesign/deporshop-uxui-tablet-inicio.png) | ![Mobile](docs/screenshots/redesign/deporshop-uxui-mobile-inicio.png) |
| 1440 px | 768 px | 390 px |

El frontend se rediseñó a partir de un design system propio hecho en Figma: [DeporShop · Design System & UI Kit](https://www.figma.com/design/Ibv9Mpnu3sfmkWkLti7Lvr/Deporshop?node-id=14-2).

El design system define:

- **Identidad:** logo con isotipo de pulso y wordmark en Archivo Black, en cuatro versiones (color, invertido, mono Bosque y mono Blanco).
- **Color:** verde como identidad. Bosque `#0B2318` para texto y fondos oscuros, Esmeralda `#0E7A4F` para la acción principal y Lima `#C8F05A` para ofertas y CTAs sobre oscuro, más neutros (Musgo, Borde, Menta, Aire) y estados (error y aviso). Las combinaciones de texto y fondo cumplen contraste AA/AAA.
- **Tipografía:** Archivo Black para títulos, Archivo para precios y Manrope para la interfaz, con una escala nombrada (Display, H1–H4, Body, Label, Price).
- **Espaciado, radios y elevación:** base de 4px, radios de 10 a 32px y botones tipo pill.
- **Iconografía:** set propio de 21 íconos de trazo 2px sobre grilla de 24px.
- **UI kit:** botones (5 variantes × 3 tamaños × estados), badges, chips, selector de talle, campos de formulario, buscador, selector de cantidad, checkbox, rating, product card, category card, benefit card, order card y line item.
- **Patrones de pantalla:** header con barra de anuncio, ítem de carrito, banner promocional y footer.

**Implementación en el código:**

- Los tokens del Figma (colores, tipografías, radios y sombras) están en [`front/tailwind.config.js`](front/tailwind.config.js) con los mismos nombres que las variables de Figma.
- Cada componente del UI kit tiene su equivalente en `front/src/components/`.
- Los íconos y gráficos se exportaron de Figma a `front/src/assets/` sin modificarlos. Se renderizan como máscara CSS para que tomen cualquier color de la paleta.
- **Responsive:**
  - Mobile (desde 375px): menú desplegable, buscador en su propia fila y grilla de productos de 2 columnas.
  - Tablet (desde 768px): buscador en el header y layouts de 2 columnas.
  - Desktop (desde 1280px): navegación completa en el header y grillas de 3 a 4 columnas.

> El diseño UX/UI y la identidad visual de DeporShop **no** están bajo la licencia MIT del código (ver [Licencia](#licencia)).

## Estructura del proyecto

```
deporshop-ecommerce/
├── back/                   # API REST (Spring Boot) — ver back/README.md
│   └── src/main/java/com/deporshop/
│       ├── controller/     # Endpoints REST
│       ├── service/        # Lógica de negocio
│       ├── repository/     # Spring Data JPA
│       ├── model/          # Entidades JPA
│       ├── dto/            # Request/response de la API
│       ├── security/       # JWT provider + filter
│       ├── exception/      # Excepciones + handler global
│       └── config/         # Security, Swagger, carga de datos
│
└── front/                  # SPA (React + TypeScript) — ver front/README.md
    └── src/
        ├── pages/          # Vistas (Home, Products, Cart, Login, etc.)
        ├── components/     # Componentes reutilizables
        ├── store/          # Zustand: productStore, cartStore, authStore
        ├── services/       # Cliente API (axios)
        └── types/          # Interfaces TypeScript
```

Ver también [ARCHITECTURE.md](ARCHITECTURE.md) para las decisiones de diseño detrás de la autenticación JWT, el manejo de estado y la separación DTO/entidad.

## Cómo correr el proyecto

### Backend

```bash
cd back
mvn spring-boot:run
```

- API: `http://localhost:8080`
- Swagger UI: `http://localhost:8080/swagger-ui/index.html`
- H2 Console (solo con `H2_CONSOLE_ENABLED=true`): `http://localhost:8080/h2-console`

Detalle completo de endpoints en [back/README.md](back/README.md).

### Frontend

```bash
cd front
npm install
npm run dev
```

- App: `http://localhost:5173`

El cliente API apunta a `http://localhost:8080/api` (ver `front/src/services/api.ts`), así que el backend tiene que estar corriendo para que la app funcione con datos reales.

## Deploy

Los dos servicios corren en **Render**, definidos como Blueprint en [`render.yaml`](render.yaml):

- **`deporshop-api`** — Web Service, Docker (`back/Dockerfile`). `JWT_SECRET` se genera solo; `CORS_ALLOWED_ORIGINS` hay que setearlo a mano con la URL del frontend.
- **`deporshop-frontend`** — Static Site (`front/`, `npm run build`, publica `dist/`). Variable de build `VITE_API_BASE_URL` apuntando a la URL de `deporshop-api` + `/api`.

**Pasos:** New → Blueprint → conectar el repo → Render detecta `render.yaml` y crea ambos servicios. Deployar `deporshop-api` primero (para tener su URL), completar `VITE_API_BASE_URL` en `deporshop-frontend` con esa URL, y por último volver a `deporshop-api` para setear `CORS_ALLOWED_ORIGINS` con la URL final del frontend.

> Nota operativa: en el free tier, el auto-deploy en cada push no siempre se dispara solo — puede hacer falta un **Manual Deploy** desde el dashboard de cada servicio. Si el backend no toma cambios de código después de un deploy que sí figura como "live", probá **"Clear build cache & deploy"** (puede haber cache de Docker desactualizada).

## Funcionalidades

- Catálogo de productos con filtro por categoría, búsqueda y orden (precio, nombre, rating)
- Carrito de compras persistido en el backend
- Registro / login con JWT, rutas protegidas (`/checkout`, `/perfil`); el token queda atado a la cuenta y el login tiene límite de intentos (`429` tras 5 fallos en 15 min por email)
- Checkout con creación real de pedidos — el precio se recalcula en el servidor a partir del producto real, nunca se confía en lo que manda el cliente
- Control de stock: el carrito no acepta cantidades inválidas ni más unidades de las que hay, y el pedido descuenta el stock en la misma transacción (todo o nada, sin vender dos veces la misma unidad con pedidos simultáneos). El stock vuelve a los valores de ejemplo en cada reinicio
- Historial de pedidos en el perfil de usuario
- Formulario de contacto con validación
- Interfaz responsiva (mobile, tablet y desktop) basada en un design system propio
- Documentación interactiva de la API vía Swagger

## Datos de ejemplo

Al iniciar, el backend carga automáticamente 3 categorías y 6 productos de ejemplo (`config/DataLoader.java`), con precios en pesos argentinos y stock. Cada pedido descuenta stock; como el catálogo no se puede editar por la API, el stock se repone solo al reiniciar. Al usar H2 en memoria, **estos datos —y cualquier usuario o pedido creado— se pierden cada vez que el servidor se reinicia o redeploya**. Si al hacer checkout en la demo en vivo da error, puede ser que el backend se haya redeployado después de que iniciaste sesión: tu sesión ya no vale (la API responde `401`). Cerrá sesión, registrate de nuevo y va a funcionar.

## Próximos pasos

- Base de datos persistente (PostgreSQL) para que usuarios y pedidos sobrevivan a un redeploy
- Reviews/ratings de productos y wishlist
- Tests E2E (Cypress) y tests de frontend (Jest/Vitest + Testing Library)
- Configurar auto-deploy confiable en Render (actualmente a veces requiere Manual Deploy)

## Licencia

Este repositorio tiene dos licencias (detalle completo en [LICENSE](LICENSE)):

- **Código fuente:** [licencia MIT](LICENSE). Podés usarlo, copiarlo y modificarlo libremente, manteniendo el aviso de copyright.
- **Diseño UX/UI e identidad visual:** © 2026 Paulo Orsini, todos los derechos reservados. Incluye el nombre y logo de DeporShop, el design system de Figma, la paleta, la iconografía y los gráficos de `front/src/assets/`. No se pueden reutilizar en otros proyectos sin autorización. Si reutilizás el código, reemplazá el diseño por uno propio.

Las fotos de producto, las tipografías (Google Fonts, SIL OFL) y las dependencias conservan sus propias licencias.
