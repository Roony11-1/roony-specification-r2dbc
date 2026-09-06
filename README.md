# roony-specification-r2dbc

[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](LICENSE)
![Java](https://img.shields.io/badge/Java-21%2B-blue)

Adaptador **Spring Data R2DBC** de **`roony-specification-core`**. Expone `R2dbcCriteriaBuilder`, que convierte `FilterConditions` en un `Criteria` de Spring Data Relational/R2DBC.

Es el equivalente reactivo de **`roony-specification-jpa`**: ambos comparten el mismo modelo y la misma semántica de filtrado, pero producen el backend de su framework:

```text
                    core
                     │
              FilterConditions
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
roony-specification-query-params → QueryParamsFilterParser (Map<String,String> → FilterConditions) [módulo separado]
       ↓
roony-specification-core         → FilterCondition, FilterConditions, FilterOperator, FilterParser, FilterException, ValueConverter
       ↓
roony-specification-r2dbc        → R2dbcCriteriaBuilder (FilterConditions → Criteria) ← ESTE MÓDULO
       ↓
Spring Data R2DBC                → R2dbcEntityTemplate (Criteria → Query → SQL → Entity)
```

## Instalación

```xml
<dependency>
    <groupId>io.github.roony11-1</groupId>
    <artifactId>roony-specification-r2dbc</artifactId>
    <version>1.0.0</version>
</dependency>
```

> `spring-data-r2dbc` (y sus transitivas: `spring-data-relational`, `spring-data-commons`, `r2dbc-spi`, `reactor-core`) llega de forma transitiva. Este módulo **no** depende de `spring-data-jpa`, `jakarta.persistence`, `spring-webflux` ni de `roony-specification-query-params`.

## Uso

```java
FilterConditions conditions = new FilterConditions()
        .add(new FilterCondition("nombre", FilterOperator.ILIKE, "Ric"))
        .add(new FilterCondition("edad", FilterOperator.GTE, "18"))
        .add(new FilterCondition("activo", FilterOperator.EQ, "true"));

Criteria criteria = new R2dbcCriteriaBuilder(conditions, Usuario.class).build();

// Spring resuelve property → columna (@Column / NamingStrategy) y ejecuta:
Query query = Query.query(criteria).with(pageable);
Flux<Usuario> flujo = template.select(Usuario.class).matching(query).all();
```

La librería resuelve únicamente:

```text
FilterConditions → Criteria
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
new R2dbcCriteriaBuilder(FilterConditions, Class<?> entityType)  // habilita ValueConverter tipado
new R2dbcCriteriaBuilder(List<FilterCondition>, Class<?> entityType)

.withCondition(FilterCondition)                                 // agrega una condición
.withConditions(List<FilterCondition>)                          // agrega varias condiciones
.withConditions(FilterConditions)                               // agrega un conjunto de condiciones

.build()                                                        // → Criteria
```

Con `FilterConditions` vacías devuelve `Criteria.empty()`. Los métodos `with*` son acumulativos.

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

> **Nota sobre `LIKE`/`ILIKE`:** igual que `JpaPredicateBuilder`, el builder siempre envuelve la palabra con `%…%`. El SQL generado difiere (JPA usa `LOWER`, R2DBC usa `UPPER`) pero el comportamiento observable es el mismo. No se añade escaping adicional de `%` / `_`, de forma coherente con JPA.

## Conversión de tipos

- Cuando se proporciona `entityType`, el builder obtiene el tipo Java de la propiedad mediante la metadata de Spring Data Relational (`RelationalPersistentEntity.getPersistentProperty(field).getType()`) y se lo pasa a `ValueConverter` (`convertValue` / `convertList`) — análogo a cómo JPA obtiene el tipo desde `Path.getJavaType()`.
- Cuando **no** se proporciona `entityType`, se usa el fallback `String` (sin conversión).
- Los valores `"null"` no se pasan a `ValueConverter` para `IS_NULL` / `IS_NOT_NULL`.

Tipos soportados por `ValueConverter` (desde `core`): primitivos y wrappers, enums, `LocalDate` / `LocalDateTime` / `Instant` / `OffsetDateTime`, `UUID`, `String`.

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

Si se pasa un campo con `.`, `R2dbcCriteriaBuilder` devuelve `FilterException` con un mensaje claro.

## Errores

`FilterException` (un `RuntimeException`) se propaga ante valores mal tipados, campos inexistentes (con `entityType`), campos anidados no soportados o campos nulos/vacíos — coherente con el resto de la librería.

## Dependencias

- `roony-specification-core` (filtros, sintaxis y `ValueConverter`)
- `spring-data-r2dbc` (compile; aporta `Criteria`/`Query` y el mapping)

**No depende de:** `spring-data-jpa`, `jakarta.persistence`, `spring-webflux`, `roony-specification-query-params`.

---

MIT License · [Roony11-1](https://github.com/roony11-1)
