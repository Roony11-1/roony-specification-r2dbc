package io.github.roony11_1.specification.r2dbc;

import java.util.ArrayList;
import java.util.List;

import org.springframework.data.r2dbc.mapping.R2dbcMappingContext;
import org.springframework.data.relational.core.mapping.RelationalMappingContext;
import org.springframework.data.relational.core.mapping.RelationalPersistentEntity;
import org.springframework.data.relational.core.mapping.RelationalPersistentProperty;
import org.springframework.data.relational.core.query.Criteria;

import io.github.roony11_1.specification.core.converter.DefaultValueConverter;
import io.github.roony11_1.specification.core.converter.IValueConverter;
import io.github.roony11_1.specification.core.exceptions.FilterErrorCode;
import io.github.roony11_1.specification.core.exceptions.FilterException;
import io.github.roony11_1.specification.core.filter.FilterCondition;
import io.github.roony11_1.specification.core.filter.FilterConditions;
import io.github.roony11_1.specification.core.filter.FilterExpression;
import io.github.roony11_1.specification.core.filter.FilterOperator;

/**
 * Convierte condiciones de filtro de {@code roony-specification-core} (2.0.0)
 * en un {@link Criteria} de Spring Data Relational/R2DBC.
 * <p>
 * Es el equivalente reactivo de {@code JpaPredicateBuilder}
 * (roony-specification-jpa): ambas clases comparten el mismo modelo
 * ({@link FilterConditions}, {@link FilterCondition}, {@link FilterOperator},
 * {@link FilterExpression}) y la misma semantica de filtrado, pero producen
 * el backend de su framework: JPA -&gt; {@code Predicate}, R2DBC -&gt;
 * {@code Criteria}.
 * <p>
 * El nombre de propiedad Java se mantiene tal cual en el {@code Criteria}; el
 * mapeo {@code propiedad -&gt; columna} (incluyendo {@code @Column} y la
 * {@code NamingStrategy}) lo resuelve Spring Data al momento de ejecutar la
 * consulta con {@code R2dbcEntityTemplate} / {@code QueryMapper}.
 * <p>
 * La conversion {@code Map<String, String> -&gt; FilterConditions} pertenece a
 * roony-specification-query-params y queda fuera de este modulo.
 * <p>
 * <b>Combinacion logica:</b> las condiciones agregadas con {@link #withCondition}
 * / {@link #withConditions} se combinan con AND. Con {@link #withExpression}
 * se acepta un {@link FilterExpression} completo (AND/OR/NOT y agrupaciones);
 * si hay condiciones acumuladas y una expresion, ambas se combinan con AND
 * (igual que {@code JpaPredicateBuilder}). {@code Spring Data Criteria} no
 * tiene un NOT generico: NOT se traduce empujando la negacion hasta las hojas
 * (De Morgan: {@code NOT(A AND B) = NOT A OR NOT B},
 * {@code NOT(A OR B) = NOT A AND NOT B}) e invirtiendo el comparador de cada
 * hoja ({@code EQ&lt;-&gt;NE}, {@code GT&lt;-&gt;LTE}, {@code IN&lt;-&gt;NOT IN},
 * {@code BETWEEN&lt;-&gt;NOT BETWEEN}, {@code LIKE&lt;-&gt;NOT LIKE},
 * {@code IS_NULL&lt;-&gt;IS_NOT_NULL}). Bajo logica trivalente SQL (3VL) esa
 * transformacion es equivalente y conserva la misma semantica {@code WHERE}
 * (solo TRUE pasa; {@code NOT UNKNOWN = UNKNOWN}).
 * <p>
 * <b>Semantica SQL 3VL</b>: una condicion sobre un campo {@code NULL} es
 * {@code UNKNOWN} (salvo {@code IS_NULL} / {@code IS_NOT_NULL}); el
 * {@code WHERE} solo conserva {@code TRUE}. Es la misma semantica que
 * {@code InMemoryFilter} y el adaptador JPA.
 * <p>
 * Casos sin representacion en {@code Criteria}: un {@code OR} vacio (falso
 * logico) lanza {@link FilterException} {@code UNSUPPORTED_TYPE}, porque
 * {@code Criteria} no tiene un literal "false" independiente de una columna.
 * Una {@code And} vacia produce {@link Criteria#empty()}.
 */
public class R2dbcCriteriaBuilder
{
    private final FilterConditions conditions;
    private final Class<?> entityType;
    private final IValueConverter converter;
    private RelationalMappingContext mappingContext;
    private FilterExpression expression;

    public R2dbcCriteriaBuilder()
    {
        this(new FilterConditions(), null, null);
    }

    public R2dbcCriteriaBuilder(FilterConditions conditions)
    {
        this(conditions, null, null);
    }

    public R2dbcCriteriaBuilder(List<FilterCondition> conditions)
    {
        this(new FilterConditions(conditions), null, null);
    }

    public R2dbcCriteriaBuilder(FilterConditions conditions, Class<?> entityType)
    {
        this(conditions, entityType, null);
    }

    public R2dbcCriteriaBuilder(List<FilterCondition> conditions, Class<?> entityType)
    {
        this(new FilterConditions(conditions), entityType, null);
    }

    public R2dbcCriteriaBuilder(FilterConditions conditions, Class<?> entityType, IValueConverter converter)
    {
        this.conditions = conditions != null ? conditions : new FilterConditions();
        this.entityType = entityType;
        this.converter = converter != null ? converter : new DefaultValueConverter();
        this.expression = null;
    }

    public R2dbcCriteriaBuilder withCondition(FilterCondition condition)
    {
        conditions.add(condition);
        return this;
    }

    public R2dbcCriteriaBuilder withConditions(List<FilterCondition> conditions)
    {
        this.conditions.addAll(conditions);
        return this;
    }

    public R2dbcCriteriaBuilder withConditions(FilterConditions conditions)
    {
        if (conditions != null)
        {
            this.conditions.addAll(conditions.getConditions());
        }
        return this;
    }

    /**
     * Fija la expresion completa (AND/OR/NOT) a traducir. Si ademas hay
     * condiciones acumuladas con {@code with*}, el resultado es su AND.
     * {@code null} limpia la expresion y deja solo las condiciones.
     */
    public R2dbcCriteriaBuilder withExpression(FilterExpression expression)
    {
        this.expression = expression;
        return this;
    }

    /**
     * Construye el {@link Criteria}. Sin condiciones ni expresion devuelve
     * {@link Criteria#empty()}; las condiciones se combinan con AND.
     */
    public Criteria build()
    {
        return walk(resolveEffectiveExpression(), false);
    }

    private FilterExpression resolveEffectiveExpression()
    {
        if (this.expression == null)
            return conditions.toExpression();

        if (conditions.isEmpty())
            return this.expression;

        return FilterExpression
            .and(conditions.toExpression(), this.expression);
    }

    private Criteria walk(FilterExpression expression, boolean negated)
    {
        return switch (expression)
        {
            case FilterExpression.Condition condition -> buildLeaf(condition.condition(), negated);
            // NOT(A AND B) = NOT A OR NOT B; en positivo, AND de las hijas
            case FilterExpression.And and -> combine(and.children(), negated, negated);
            // NOT(A OR B) = NOT A AND NOT B; en positivo, OR de las hijas
            case FilterExpression.Or or -> combine(or.children(), !negated, negated);
            case FilterExpression.Not not -> walk(not.child(), !negated);
        };
    }

    /**
     * Combina las hijas ya caminadas. {@code or} = true produce un grupo OR;
     * false, un grupo AND. {@code childNegated} se propaga a cada hija.
     */
    private Criteria combine(List<FilterExpression> children, boolean or, boolean childNegated)
    {
        if (children.isEmpty())
        {
            if (or)
            {
                throw new FilterException(
                    FilterErrorCode.UNSUPPORTED_TYPE, null,
                    "Una expresion OR vacia no tiene representacion en Criteria de R2DBC;"
                        + " Criteria no admite un literal falso independiente de una columna");
            }

            return Criteria.empty();
        }

        List<Criteria> built = new ArrayList<>(children.size());

        for (FilterExpression child : children)
            built.add(walk(child, childNegated));

        if (built.size() == 1)
            return built.get(0);

        if (!or)
            return Criteria.from(built);

        // Criteria.empty().or(grupo) perderia el OR (el combinator inicial
        // manda AND): el OR se construye plegando desde el primer hijo.
        Criteria result = built.get(0);

        for (int i = 1; i < built.size(); i++)
            result = result.or(built.get(i));

        return result;
    }

    private Criteria buildLeaf(FilterCondition condition, boolean negated)
    {
        String field = condition.getField();

        if (field == null || field.isBlank())
        {
            throw new FilterException(
                FilterErrorCode.INVALID_FIELD, field,
                "El campo del filtro no puede ser nulo o vacio");
        }

        if (field.contains("."))
        {
            throw new FilterException(
                FilterErrorCode.INVALID_FIELD, field,
                "Campo anidado no soportado en R2DBC: " + field
                    + ". Usa un alias a columna plana (roony-specification-query-params)");
        }

        try
        {
            return buildCriteria(condition, negated);
        }
        catch (FilterException e)
        {
            throw e.withField(field);
        }
        catch (RuntimeException e)
        {
            throw new FilterException(
                FilterErrorCode.INVALID_VALUE, field,
                "Error procesando filtro para el campo: " + field, e);
        }
    }

    private Criteria buildCriteria(FilterCondition condition, boolean negated)
    {
        String field = condition.getField();
        Class<?> javaType = resolveJavaType(field);
        FilterOperator operator = condition.getOperator();

        return switch (operator)
        {
            case IS_NULL -> negated
                ? Criteria.where(field).isNotNull()
                : Criteria.where(field).isNull();
            case IS_NOT_NULL -> negated
                ? Criteria.where(field).isNull()
                : Criteria.where(field).isNotNull();
            case IN -> negated
                ? Criteria.where(field).notIn(converter.convertList(javaType, requireValue(condition, "IN")))
                : Criteria.where(field).in(converter.convertList(javaType, requireValue(condition, "IN")));
            case BETWEEN -> negated
                ? Criteria.where(field).notBetween(
                    converter.convertValue(javaType, requireValue(condition, "BETWEEN")),
                    converter.convertValue(javaType, requireValue2(condition, "BETWEEN")))
                : Criteria.where(field).between(
                    converter.convertValue(javaType, requireValue(condition, "BETWEEN")),
                    converter.convertValue(javaType, requireValue2(condition, "BETWEEN")));
            case LIKE -> negated
                ? Criteria.where(field).notLike(likePattern(condition))
                : Criteria.where(field).like(likePattern(condition));
            case ILIKE -> (negated
                ? Criteria.where(field).notLike(likePattern(condition))
                : Criteria.where(field).like(likePattern(condition))).ignoreCase(true);
            default -> buildComparison(field, operator, javaType, condition, negated);
        };
    }

    private Criteria buildComparison(String field, FilterOperator operator, Class<?> javaType,
        FilterCondition condition, boolean negated)
    {
        Object value = converter.convertValue(javaType, requireValue(condition, operator.name()));

        // Con negacion, el comparador se invierte (equivalente bajo 3VL)
        return switch (operator)
        {
            case EQ -> negated ? Criteria.where(field).not(value) : Criteria.where(field).is(value);
            case NE -> negated ? Criteria.where(field).is(value) : Criteria.where(field).not(value);
            case GT -> negated
                ? Criteria.where(field).lessThanOrEquals(value)
                : Criteria.where(field).greaterThan(value);
            case GTE -> negated
                ? Criteria.where(field).lessThan(value)
                : Criteria.where(field).greaterThanOrEquals(value);
            case LT -> negated
                ? Criteria.where(field).greaterThanOrEquals(value)
                : Criteria.where(field).lessThan(value);
            case LTE -> negated
                ? Criteria.where(field).greaterThan(value)
                : Criteria.where(field).lessThanOrEquals(value);
            default -> throw new FilterException(
                FilterErrorCode.INVALID_OPERATOR, field,
                "Operador no soportado: " + operator);
        };
    }

    private static String likePattern(FilterCondition condition)
    {
        return "%" + String.valueOf(condition.getValue()) + "%";
    }

    private static Object requireValue(FilterCondition condition, String operatorName)
    {
        Object value = condition.getValue();

        if (value == null)
            throw new FilterException(
                FilterErrorCode.MISSING_VALUE, condition.getField(),
                operatorName + " requiere un valor");

        return value;
    }

    private static Object requireValue2(FilterCondition condition, String operatorName)
    {
        Object value = condition.getValue2();

        if (value == null)
            throw new FilterException(
                FilterErrorCode.MISSING_VALUE, condition.getField(),
                operatorName + " requiere un segundo valor");

        return value;
    }

    private Class<?> resolveJavaType(String field)
    {
        if (entityType == null)
        {
            return String.class;
        }

        RelationalPersistentEntity<?> entity = mappingContext().getRequiredPersistentEntity(entityType);
        RelationalPersistentProperty property = entity.getPersistentProperty(field);

        if (property == null)
        {
            throw new FilterException(
                FilterErrorCode.INVALID_FIELD, field,
                "Campo inexistente: " + field);
        }

        Class<?> type = property.getType();
        return type != null ? type : String.class;
    }

    private RelationalMappingContext mappingContext()
    {
        if (mappingContext == null)
        {
            mappingContext = new R2dbcMappingContext();
        }
        return mappingContext;
    }
}
