package io.github.roony11_1.specification.r2dbc;

import io.github.roony11_1.specification.core.FilterCondition;
import io.github.roony11_1.specification.core.FilterConditions;
import io.github.roony11_1.specification.core.FilterException;
import io.github.roony11_1.specification.core.FilterOperator;
import io.github.roony11_1.specification.core.ValueConverter;

import java.util.ArrayList;
import java.util.List;

import org.springframework.data.r2dbc.mapping.R2dbcMappingContext;
import org.springframework.data.relational.core.mapping.RelationalMappingContext;
import org.springframework.data.relational.core.mapping.RelationalPersistentEntity;
import org.springframework.data.relational.core.mapping.RelationalPersistentProperty;
import org.springframework.data.relational.core.query.Criteria;
import org.springframework.data.relational.core.query.Criteria.CriteriaStep;

/**
 * Convierte las condiciones de filtro de roony-specification-core en un
 * {@link Criteria} de Spring Data Relational/R2DBC.
 * <p>
 * Es el equivalente reactivo de JpaPredicateBuilder (roony-specification-jpa):
 * ambas clases comparten el mismo modelo ({@link FilterConditions},
 * {@link FilterCondition}, {@link FilterOperator}, {@link ValueConverter}) y la
 * misma semantica de filtrado, pero producen el backend de su framework:
 * JPA → {@code Predicate}, R2DBC → {@code Criteria}.
 * <p>
 * El nombre de propiedad Java se mantiene tal cual en el {@code Criteria}; el
 * mapeo {@code propiedad → columna} (incluyendo {@code @Column} y la
 * {@code NamingStrategy}) lo resuelve Spring Data al momento de ejecutar la
 * consulta con {@code R2dbcEntityTemplate} / {@code QueryMapper}.
 * <p>
 * La conversion {@code Map<String, String> → FilterConditions} pertenece a
 * roony-specification-query-params y queda fuera de este modulo.
 */
public class R2dbcCriteriaBuilder
{
    private final FilterConditions conditions;
    private final Class<?> entityType;
    private RelationalMappingContext mappingContext;

    public R2dbcCriteriaBuilder()
    {
        this(new FilterConditions(), null);
    }

    public R2dbcCriteriaBuilder(FilterConditions conditions)
    {
        this(conditions, null);
    }

    public R2dbcCriteriaBuilder(List<FilterCondition> conditions)
    {
        this(new FilterConditions(conditions), null);
    }

    public R2dbcCriteriaBuilder(FilterConditions conditions, Class<?> entityType)
    {
        this.conditions = conditions != null ? conditions : new FilterConditions();
        this.entityType = entityType;
    }

    public R2dbcCriteriaBuilder(List<FilterCondition> conditions, Class<?> entityType)
    {
        this(new FilterConditions(conditions), entityType);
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
     * Construye el {@link Criteria}. Con {@code FilterConditions} vacias
     * devuelve {@link Criteria#empty()}; las condiciones se combinan con AND.
     */
    public Criteria build()
    {
        List<FilterCondition> conditionList = conditions.getConditions();

        if (conditionList.isEmpty())
        {
            return Criteria.empty();
        }

        List<Criteria> criteriaList = new ArrayList<>(conditionList.size());

        for (FilterCondition condition : conditionList)
        {
            try
            {
                criteriaList.add(buildCriteria(condition));
            }
            catch (FilterException e)
            {
                throw e;
            }
            catch (Exception e)
            {
                throw new FilterException("Error procesando filtro para el campo: " + condition.getField(), e);
            }
        }

        return Criteria.from(criteriaList);
    }

    private Criteria buildCriteria(FilterCondition condition)
    {
        String field = condition.getField();

        if (field == null || field.isEmpty())
        {
            throw new FilterException("El campo del filtro no puede ser nulo o vacío");
        }

        if (field.contains("."))
        {
            throw new FilterException("Campo anidado no soportado en R2DBC: " + field
                    + ". Usa un alias a columna plana (roony-specification-query-params)");
        }

        Class<?> javaType = resolveJavaType(field);
        FilterOperator operator = condition.getOperator();

        switch (operator)
        {
            case IS_NULL:
                return Criteria.where(field).isNull();
            case IS_NOT_NULL:
                return Criteria.where(field).isNotNull();
            case IN:
                return Criteria.where(field).in(ValueConverter.convertList(javaType,
                    condition.getValue() != null ? condition.getValue().toString() : null));
            case BETWEEN:
                return Criteria.where(field).between(
                    toValue(javaType, condition.getValue()),
                    toValue(javaType, condition.getValue2()));
            case LIKE:
                return Criteria.where(field).like(
                    "%" + (condition.getValue() != null ? condition.getValue().toString() : "") + "%");
            case ILIKE:
                return Criteria.where(field).like(
                    "%" + (condition.getValue() != null ? condition.getValue().toString() : "") + "%")
                    .ignoreCase(true);
            default:
                Object value = ValueConverter.convertValue(javaType,
                    condition.getValue() != null ? condition.getValue().toString() : null);
                return buildComparison(field, operator, value);
        }
    }

    private Criteria buildComparison(String field, FilterOperator operator, Object value)
    {
        CriteriaStep step = Criteria.where(field);

        switch (operator)
        {
            case EQ:
                return step.is(value);
            case NE:
                return step.not(value);
            case GT:
                return step.greaterThan(value);
            case GTE:
                return step.greaterThanOrEquals(value);
            case LT:
                return step.lessThan(value);
            case LTE:
                return step.lessThanOrEquals(value);
            default:
                throw new FilterException("Operador no soportado: " + operator);
        }
    }

    private Object toValue(Class<?> javaType, Object value)
    {
        return ValueConverter.convertValue(javaType, value != null ? value.toString() : null);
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
            throw new FilterException("Campo inexistente: " + field);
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