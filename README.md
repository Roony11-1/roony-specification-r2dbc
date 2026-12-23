# roony-specification-r2dbc

[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](LICENSE)
![Java](https://img.shields.io/badge/Java-21%2B-blue)

Adaptador **Spring Data R2DBC** de **`roony-specification-core` 2.4.0**. Expone `R2dbcCriteriaBuilder`, que convierte `FilterConditions` y `FilterExpression` en un `Criteria` de Spring Data Relational/R2DBC.

Es el equivalente reactivo de **`roony-specification-jpa`**: ambos comparten el mismo modelo y la misma semántica de filtrado, pero producen el backend de su framework:

```text
                    core
                     │
        FilterConditions / FilterExpression
                 /        \
                ↓          ↓
              JPA        R2DBC      ← este módulo
                ↓          ↓
           Predicate    Criteria
                ↓          ↓
        Spring Data JPA   Spring Data R2DBC
```

## Arquitectura

```text
HTTP/query params
       ↓
roony-specification-query-params → QueryParamsFilterParser (Map<String,String> → FilterConditions/FilterExpression) [módulo separado]
       ↓
roony-specification-core         → FilterCondition, FilterConditions, FilterExpression, FilterOperator, IFilterParser, FilterException, IValueConverter
       ↓
roony-specification-r2dbc        → R2dbcCriteriaBuilder (FilterConditions/FilterExpression → Criteria) ← ESTE MÓDULO
       ↓
Spring Data R2DBC                → R2dbcEntityTemplate (Criteria → Query → SQL → Entity)
```

## Instalación

```xml
<dependency>
    <groupId>io.github.roony11-1</groupId>
    <artifactId>roony-specification-r2dbc</artifactId>
    <version>2.4.0</version>
</dependency>
```

Este módulo depende de `roony-specification-core` **2.4.0** (requiere Java 21).

> `spring-data-r2dbc` (y sus transitivas: `spring-data-relational`, `spring-data-commons`, `r2dbc-spi`, `reactor-core`) se declara con scope **`provided`**: la aplicación Spring Boot ya lo aporta. Este módulo **no** depende de `spring-data-jpa`, `jakarta.persistence`, `spring-webflux` ni de `roony-specification-query-params`.

## Uso

```java
import io.github.roony11_1.specification.core.filter.FilterCondition;
import io.github.roony11_1.specification.core.filter.FilterConditions;
import io.github.roony11_1.specification.core.filter.FilterExpression;
import io.github.roony11_1.specification.core.filter.FilterOperator;

// Capa fluida de alto nivel + allowlist automática (@Filterable / @FilterMode en el modelo)
R2dbcCriteriaBuilder builder = new R2dbcCriteriaBuilder(new FilterConditions(), Usuario.class)
        .iLike("nombre", "Ric")
        .withWhen(edad, (b, v) -> b.greaterThanOrEqualTo("edad", v))
        .equalTo("activo", true);

Criteria criteria = builder.build();

// Equivalente con constructores (todas las versiones)
FilterConditions conditions = new FilterConditions()
        .add(new FilterCondition("nombre", FilterOperator.ILIKE, "Ric"))
        .add(new FilterCondition("edad", FilterOperator.GTE, "18"))
        .add(new FilterCondition("activo", FilterOperator.EQ, "true"));

Criteria criteriaFromConditions = new R2dbcCriteriaBuilder(conditions, Usuario.class).build();

// Expresión completa (AND/OR/NOT):
FilterExpression expr = FilterExpression.and(
        FilterExpression.or(
                FilterExpression.condition(new FilterCondition("nombre", FilterOperator.EQ, "A")),
                FilterExpression.condition(new FilterCondition("nombre", FilterOperator.EQ, "B"))),
        FilterExpression.not(
                FilterExpression.condition(new FilterCondition("activo", FilterOperator.EQ, "false"))));

Criteria criteria2 = new R2dbcCriteriaBuilder(new FilterConditions(), Usuario.class)
        .withExpression(expr)
        .build();

// Spring resuelve property → columna (@Column / NamingStrategy) y ejecuta:
Query query = Query.query(criteria).with(pageable);
Flux<Usuario> flujo = template.select(Usuario.class).matching(query).all();
```

La librería resuelve únicamente:

```text
FilterConditions / FilterExpression → Criteria
```

y Spring resuelve:

```text
Criteria → Query → SQL → Entity
```

### Ejemplo de consumo con WebFlux (solo ejemplo, sin dependencia)

`QueryParamsFilterParser` pertenece a `roony-specification-query-params`, módulo independiente:

```java
@GetMapping
public Flux<Usuario> listar(@RequestParam Map<String, String> params) {
    var conditions = QueryParamsFilterParser.parse(params); // módulo query-params

    var criteria = new R2dbcCriteriaBuilder(conditions, Usuario.class).build();

    var query = Query.query(criteria);

    return template.select(Usuario.class).matching(query).all();
}
```

## API

```java
new R2dbcCriteriaBuilder()                                     // sin condiciones
new R2dbcCriteriaBuilder(FilterConditions)
new R2dbcCriteriaBuilder(List<FilterCondition>)
new R2dbcCriteriaBuilder(Class<?> entityType)                 // habilita allowlist STRICT/@FilterMode + conversión tipada
new R2dbcCriteriaBuilder(Class<?> entityType, IValueConverter)
new R2dbcCriteriaBuilder(FilterConditions, Class<?> entityType)  // habilita allowlist + conversión tipada por property
new R2dbcCriteriaBuilder(List<FilterCondition>, Class<?> entityType)
new R2dbcCriteriaBuilder(FilterConditions, Class<?> entityType, IValueConverter)

.withCondition(FilterCondition)                                 // agrega una condición (AND)
.withConditions(List<FilterCondition>)                          // agrega varias condiciones (AND)
.withConditions(FilterConditions)                               // agrega un conjunto de condiciones (AND)
// Capa de alto nivel (delegan en FilterCondition.where(...)):
.equalTo(field, value) / notEqualTo / greaterThan / greaterThanOrEqualTo / lessThan / lessThanOrEqualTo
.between(field, min, max) / in(field, Collection<?>|Object...) / isNull / isNotNull / like / iLike
.withWhen(valor, (builder, valor) -> ...)                       // compacto: omite null y String en blanco
.withWhen(valor, predicado, valor -> FilterCondition)           // agrega la condición solo si aplica
.withWhen(valor, predicado, (builder, valor) -> ...)            // variante de alto nivel (BiConsumer)
.withWhen(boolean, Supplier<FilterCondition>)                   // variante sin valor
.withWhen(boolean, builder -> ...)                              // variante sin valor de alto nivel (Consumer)
.withGroup(Consumer<FilterConditions>)                          // agrega un grupo de condiciones
.withExpression(FilterExpression)                               // expresión completa AND/OR/NOT
.withFilterable(FilterableFields)                               // allowlist explícita; null la limpia
.policy(FilterPolicy)                                           // override puntual (STRICT default/OPEN)
@Deprecated(forRemoval = true) .withFilterable(Class<?>)        // compatibilidad: usar constructor con Class
@Deprecated(forRemoval = true) .withFilterable(Class<?>, FilterableModel)
.effectiveExpression()                                          // condiciones + expresión combinadas (AND)

.build()                                                        // → Criteria (valida la allowlist antes de construir)
```

Con `FilterConditions` vacías (y sin expresión) devuelve `Criteria.empty()`. Una `FilterExpression.And` vacía también produce `Criteria.empty()`. Los métodos `with*` de condiciones son acumulativos; `withExpression` fija la expresión (reemplaza la anterior; `null` la limpia). Si hay condiciones acumuladas **y** una expresión, ambas se combinan con **AND** (igual que `JpaPredicateBuilder`).

### NOT sin `Criteria.not`

`Criteria` de Spring Data no tiene un NOT genérico. Este módulo traduce `NOT` empujando la negación hasta las hojas (De Morgan: `NOT(A AND B) = NOT A OR NOT B`, `NOT(A OR B) = NOT A AND NOT B`) e invirtiendo el comparador de cada hoja. Bajo semántica SQL 3VL esa transformación es equivalente a `NOT(...)` y conserva el mismo resultado en un `WHERE` (solo pasa `TRUE`). Un `OR` vacío no tiene representación en `Criteria` (no hay un literal falso independiente de una columna) y lanza `FilterException` con código `UNSUPPORTED_EXPRESSION`.

## Operadores soportados (paridad con JPA)

| Operador | R2DBC | Semántica |
|---|---|---|
| `EQ` | `where(f).is(v)` | `campo = valor` |
| `NE` | `where(f).not(v)` | `campo <> valor` |
| `GT` / `GTE` / `LT` / `LTE` | `greaterThan` / `greaterThanOrEquals` / `lessThan` / `lessThanOrEquals` | comparaciones |
| `IN` | `where(f).in(Collection)` | `campo IN (…)` |
| `BETWEEN` | `where(f).between(v1, v2)` | `campo BETWEEN a AND b` |
| `LIKE` | `where(f).like("%v%")` | `campo LIKE '%valor%'` (wildcards añadidas por el builder, igual que JPA) |
| `ILIKE` | `where(f).like("%v%").ignoreCase(true)` | `campo LIKE '%valor%'` case-insensitive |
| `IS_NULL` / `IS_NOT_NULL` | `isNull()` / `isNotNull()` | `campo IS [NOT] NULL` |

Con negación (`NOT hoja`): `EQ↔NE`, `GT↔LTE`, `GTE↔LT`, `LT↔GTE`, `LTE↔GT`, `IN↔NOT IN` (`notIn`), `BETWEEN↔NOT BETWEEN` (`notBetween`), `LIKE↔NOT LIKE` (`notLike`; `ILIKE` niega manteniendo `ignoreCase`), `IS_NULL↔IS_NOT_NULL`.

> **Nota sobre `LIKE`/`ILIKE`:** igual que `JpaPredicateBuilder`, el builder siempre envuelve la palabra con `%…%`. El SQL generado difiere (JPA usa `LOWER`, R2DBC usa `UPPER`) pero el comportamiento observable es el mismo. No se añade escaping adicional de `%` / `_`, de forma coherente con JPA.

## Semántica SQL 3VL

Este módulo usa la semántica del motor SQL (3VL), alineada con `InMemoryFilter` de core y con JPA: una condición sobre un campo `NULL` es `UNKNOWN` (salvo `IS_NULL` / `IS_NOT_NULL`); `NOT UNKNOWN = UNKNOWN`; `UNKNOWN AND FALSE = FALSE`; `UNKNOWN OR TRUE = TRUE`. Como en un `WHERE`, solo se conserva `TRUE`. La misma `FilterExpression` selecciona las mismas filas en memoria que en base de datos (salvo diferencias propias de cada BD, p. ej. `LIKE`/`ILIKE`). Ver `FilterExpression` en el README de `roony-specification-core`.

## Conversión de tipos y valores tipados

- Cuando se proporciona `entityType`, el builder obtiene el tipo Java de la propiedad mediante la metadata de Spring Data Relational (`RelationalPersistentEntity.getPersistentProperty(field).getType()`) y convierte con un `IValueConverter` (`convertValue` / `convertList(Class, Object)`; por defecto `DefaultValueConverter`) — análogo a cómo JPA obtiene el tipo desde `Path.getJavaType()`.
- Cuando **no** se proporciona `entityType`, se usa el fallback `String` (sin conversión).
- Los valores pueden venir como texto (query params) o **ya tipados** desde código Java: `IN` acepta una `Collection`/array tipados además de la cadena `"1,2,3"`, y los escalares que ya son del tipo de la propiedad no pasan por una conversión textual. Ver «Valores ya tipados» en el README de `roony-specification-core`.
- Los operadores unarios (`IS_NULL` / `IS_NOT_NULL`) no convierten valores. La aridad se valida al construir el `FilterCondition` en core (`MISSING_VALUE` / `INVALID_ARITY`).

Tipos soportados por `DefaultValueConverter` (desde `core`): primitivos y wrappers, enums, `LocalDate` / `LocalDateTime` / `LocalTime` / `Instant` / `OffsetDateTime`, `UUID`, `String`.

## Mapping de propiedades

Los filtros usan **nombres de propiedad Java**. El `Criteria` conserva el nombre de propiedad y Spring Data lo resuelve a columna en tiempo de ejecución:

```java
class Usuario {
    @Column("nombre_completo") private String nombre;
    private LocalDate fechaAlta;
}
```

| Filtro (property Java) | SQL (columna, resuelta por Spring) |
|---|---|
| `nombre:eq:Ricardo` | `nombre_completo = ?` |
| `fechaAlta:gte:2026-01-01` | `fecha_alta >= ?` |

Se usa la infraestructura de Spring Data (`@Column`, `NamingStrategy` camelCase→snake_case), no un sistema de mapping paralelo.

### Aliases HTTP ≠ propiedad Java ≠ columna SQL

Son conceptos distintos y en capas diferentes:

```text
HTTP ?comuna=…   --alias HTTP-->   propiedad Java comunaNombre   --Spring Data-->   columna comuna_nombre
   query-params                          r2dbc (Metadata)              r2dbc ejecución
```

Los alias HTTP pertenecen **exclusivamente** a `roony-specification-query-params` (`Map<String,String>` → `FilterConditions`). Por eso `R2dbcCriteriaBuilder` **no** expone `withAliases`.

## Campos anidados

`JpaPredicateBuilder` soporta rutas con puntos (`sucursal.nombre`) porque JPA resuelve `root.get("sucursal").get("nombre")` (joins).

R2DBC **no** tiene joins de navegación en `Criteria`. Para obtener una consulta equivalente usa un **alias a columna plana** (perteneciente a `query-params`):

```java
// HTTP: ?comuna=like:la → filter over comunaNombre (una propiedad plana)
var conditions = QueryParamsFilterParser.parse(params, Map.of("comuna", "comunaNombre"));
```

Si se pasa un campo con `.`, `R2dbcCriteriaBuilder` devuelve `FilterException` `INVALID_FIELD` con un mensaje claro.

## Errores

`FilterException` (un `RuntimeException`, de core 2.4.0) se propaga con su `FilterErrorCode` estable: `INVALID_FIELD` (campos inexistentes con `entityType`, campos nulos/vacíos o no permitidos por la allowlist), `INVALID_FIELD` para campos anidados no soportados (`a.b`), `UNSUPPORTED_EXPRESSION` para un `OR` vacío sin representación, `INVALID_VALUE` para valores mal tipados, y los códigos de sintaxis/aridad de core (`MISSING_VALUE`, `INVALID_ARITY`, `INVALID_COLLECTION`, `INVALID_SYNTAX`, `INVALID_OPERATOR`).

## Allowlist de campos (`@Filterable`, `@FilterMode`, `@NotFilterable`)

La clase de entidad se pasa **directa al constructor** (`new R2dbcCriteriaBuilder(Producto.class)`, `new R2dbcCriteriaBuilder(conditions, Producto.class)`), lo que activa la allowlist automáticamente; `withFilterable(FilterableFields)` permite una allowlist explícita y `withFilterable((FilterableFields) null)` la limpia. La política se resuelve con precedencia `policy(FilterPolicy)` (override del builder) > `@FilterMode` del modelo > default `FilterPolicy.STRICT` (definido en `AbstractFilterBuilder`). En **`STRICT`** (default-deny) solo son filtrables los campos con `@Filterable`/`FilterableModel`; en **`OPEN`** todos los campos legibles salvo los marcados con **`@NotFilterable`**, que **gana siempre**, incluso si el mismo miembro también tiene `@Filterable`. `build()` valida la expresión efectiva completa (`effectiveExpression()`) antes de construir el `Criteria` y rechaza campos u operadores no permitidos con `FilterException` (`INVALID_FIELD` / `INVALID_OPERATOR`), sin tocar la base de datos. Los overloads `withFilterable(Class<?>)` y `withFilterable(Class<?>, FilterableModel)` quedan deprecados (`@Deprecated(forRemoval = true)`) y siguen funcionando igual durante la 2.x. El comportamiento es idéntico al de `roony-specification-jpa` y `roony-specification-spring`; ver [Campos filtrables (allowlist)](../roony-specification-core/README.md#campos-filtrables-allowlist) en core.

## Dependencias

- `roony-specification-core` 2.4.0 (filtros, sintaxis, `IValueConverter`, expresiones, allowlist y políticas)
- `spring-data-r2dbc` 3.5.13 (`provided`; aporta `Criteria`/`Query` y el mapping)

**No depende de:** `spring-data-jpa`, `jakarta.persistence`, `spring-webflux`, `roony-specification-query-params`.

---

MIT License · [Roony11-1](https://github.com/roony11-1)
