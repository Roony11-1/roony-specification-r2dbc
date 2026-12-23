package io.github.roony11_1.specification.r2dbc;

import org.junit.jupiter.api.Test;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;
import org.springframework.data.relational.core.query.Criteria;
import org.springframework.data.relational.core.query.CriteriaDefinition;
import org.springframework.data.relational.core.query.CriteriaDefinition.Combinator;
import org.springframework.data.relational.core.query.CriteriaDefinition.Comparator;
import org.springframework.data.util.Pair;

import io.github.roony11_1.specification.core.exceptions.FilterErrorCode;
import io.github.roony11_1.specification.core.exceptions.FilterException;
import io.github.roony11_1.specification.core.filter.FilterCondition;
import io.github.roony11_1.specification.core.filter.FilterConditions;
import io.github.roony11_1.specification.core.filter.FilterExpression;
import io.github.roony11_1.specification.core.filter.FilterMode;
import io.github.roony11_1.specification.core.filter.FilterOperator;
import io.github.roony11_1.specification.core.filter.FilterPolicy;
import io.github.roony11_1.specification.core.filter.Filterable;
import io.github.roony11_1.specification.core.filter.FilterableFields;
import io.github.roony11_1.specification.core.filter.NotFilterable;
import io.github.roony11_1.specification.core.filter.FilterMode;
import io.github.roony11_1.specification.core.filter.FilterPolicy;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class R2dbcCriteriaBuilderTest {

    @Table("productos")
    @FilterMode(FilterPolicy.OPEN)
    static class Producto {
        @Id
        private Long id;
        private String nombre;
        private Double temperaturaMin;
        private Boolean activo;
        private Integer edad;
    }

    @Table("productos")
    static class ProductoFiltrable {
        @Filterable
        private String nombre;
        @Filterable(operators = FilterOperator.EQ)
        private Integer edad;
        private String secreto;
    }

    private static void assertSimple(Criteria internal, String column, Comparator comparator, Object value) {
        assertSimple(internal, column, comparator, value, false);
    }

    private static void assertSimple(Criteria internal, String column, Comparator comparator, Object value,
            boolean ignoreCase) {
        assertThat(internal.isEmpty()).isFalse();
        assertThat(internal.isGroup()).isFalse();
        assertThat(internal.getColumn().getReference()).isEqualTo(column);
        assertThat(internal.getComparator()).isEqualTo(comparator);
        assertThat(internal.getValue()).isEqualTo(value);
        assertThat(internal.isIgnoreCase()).isEqualTo(ignoreCase);
    }

    private static void assertSingle(Criteria build, String column, Comparator comparator, Object value) {
        assertThat(build.isGroup()).isFalse();
        assertSimple(build, column, comparator, value);
    }

    private static FilterExpression cond(String field, FilterOperator op, Object value) {
        return FilterExpression.condition(new FilterCondition(field, op, value));
    }

    @Test
    void sinCondicionesDevuelveCriteriaVacio() {
        Criteria criteria = new R2dbcCriteriaBuilder().build();

        assertThat(criteria).isSameAs(Criteria.empty());
    }

    @Test
    void constructorNullCreaFilterConditionsVacio() {
        Criteria criteria = new R2dbcCriteriaBuilder((FilterConditions) null).build();

        assertThat(criteria).isSameAs(Criteria.empty());
    }

    @Test
    void constructorConFilterConditions() {
        var conditions = new FilterConditions();
        conditions.add(new FilterCondition("nombre", FilterOperator.EQ, "test"));

        Criteria criteria = new R2dbcCriteriaBuilder(conditions).build();

        assertSingle(criteria, "nombre", Comparator.EQ, "test");
    }

    @Test
    void constructorConListaDeCondiciones() {
        var conditions = List.of(new FilterCondition("nombre", FilterOperator.EQ, "test"));

        Criteria criteria = new R2dbcCriteriaBuilder(conditions).build();

        assertSingle(criteria, "nombre", Comparator.EQ, "test");
    }

    @Test
    void equalityConvierteElValorSegunElTipoDeLaEntidad() {
        var builder = new R2dbcCriteriaBuilder(new FilterConditions(), Producto.class)
                .withCondition(new FilterCondition("id", FilterOperator.EQ, "5"));

        assertSingle(builder.build(), "id", Comparator.EQ, 5L);
    }

    @Test
    void equalityAceptaValorYaTipado() {
        var builder = new R2dbcCriteriaBuilder(new FilterConditions(), Producto.class)
                .withCondition(new FilterCondition("id", FilterOperator.EQ, 5L));

        assertSingle(builder.build(), "id", Comparator.EQ, 5L);
    }

    @Test
    void sinEntityTypeUsaFallbackString() {
        var builder = new R2dbcCriteriaBuilder()
                .withCondition(new FilterCondition("id", FilterOperator.EQ, "5"));

        assertSingle(builder.build(), "id", Comparator.EQ, "5");
    }

    @Test
    void neGeneraNotEqual() {
        var builder = new R2dbcCriteriaBuilder()
                .withCondition(new FilterCondition("nombre", FilterOperator.NE, "X"));

        assertSingle(builder.build(), "nombre", Comparator.NEQ, "X");
    }

    @Test
    void gtGteLtLteGeneranComparaciones() {
        var builder = new R2dbcCriteriaBuilder(new FilterConditions(), Producto.class)
                .withCondition(new FilterCondition("edad", FilterOperator.GT, "18"))
                .withCondition(new FilterCondition("edad", FilterOperator.GTE, "18"))
                .withCondition(new FilterCondition("temperaturaMin", FilterOperator.LT, "0"))
                .withCondition(new FilterCondition("temperaturaMin", FilterOperator.LTE, "10"));

        Criteria criteria = builder.build();

        assertThat(criteria.isGroup()).isTrue();
        List<CriteriaDefinition> group = criteria.getGroup();
        assertThat(group).hasSize(4);
        assertSimple((Criteria) group.get(0), "edad", Comparator.GT, 18);
        assertSimple((Criteria) group.get(1), "edad", Comparator.GTE, 18);
        assertSimple((Criteria) group.get(2), "temperaturaMin", Comparator.LT, 0.0);
        assertSimple((Criteria) group.get(3), "temperaturaMin", Comparator.LTE, 10.0);
    }

    @Test
    void isNullGeneraCriteriaSinValor() {
        var builder = new R2dbcCriteriaBuilder()
                .withCondition(new FilterCondition("descripcion", FilterOperator.IS_NULL, null));

        assertSingle(builder.build(), "descripcion", Comparator.IS_NULL, null);
    }

    @Test
    void isNotNullGeneraCriteriaSinValor() {
        var builder = new R2dbcCriteriaBuilder()
                .withCondition(new FilterCondition("descripcion", FilterOperator.IS_NOT_NULL, null));

        assertSingle(builder.build(), "descripcion", Comparator.IS_NOT_NULL, null);
    }

    @Test
    void likeGeneraCriteriaConWildcards() {
        var builder = new R2dbcCriteriaBuilder()
                .withCondition(new FilterCondition("nombre", FilterOperator.LIKE, "Ric"));

        Criteria criteria = builder.build();

        assertSingle(criteria, "nombre", Comparator.LIKE, "%Ric%");
    }

    @Test
    void likeConValorNuloFallaAlConstruirLaCondicion() {
        assertThatThrownBy(() -> new FilterCondition("nombre", FilterOperator.LIKE, null))
                .isInstanceOf(FilterException.class)
                .extracting(e -> ((FilterException) e).getCode())
                .isEqualTo(FilterErrorCode.MISSING_VALUE);
    }

    @Test
    void ilikeGeneraCriteriaCaseInsensitive() {
        var builder = new R2dbcCriteriaBuilder()
                .withCondition(new FilterCondition("nombre", FilterOperator.ILIKE, "Ric"));

        Criteria criteria = builder.build();

        assertSimple(criteria, "nombre", Comparator.LIKE, "%Ric%", true);
    }

    @Test
    void ilikeConValorNuloFallaAlConstruirLaCondicion() {
        assertThatThrownBy(() -> new FilterCondition("nombre", FilterOperator.ILIKE, null))
                .isInstanceOf(FilterException.class)
                .extracting(e -> ((FilterException) e).getCode())
                .isEqualTo(FilterErrorCode.MISSING_VALUE);
    }

    @Test
    void inConvierteCadaElementoDeLaLista() {
        var builder = new R2dbcCriteriaBuilder(new FilterConditions(), Producto.class)
                .withCondition(new FilterCondition("id", FilterOperator.IN, "1,2,3"));

        Criteria criteria = builder.build();

        assertSingle(criteria, "id", Comparator.IN, List.of(1L, 2L, 3L));
    }

    @Test
    void inAceptaColeccionYaTipada() {
        var builder = new R2dbcCriteriaBuilder(new FilterConditions(), Producto.class)
                .withCondition(new FilterCondition("id", FilterOperator.IN, List.of(1L, 2L, 3L)));

        Criteria criteria = builder.build();

        assertSingle(criteria, "id", Comparator.IN, List.of(1L, 2L, 3L));
    }

    @Test
    void inSobreEnterosConvierteCadaElemento() {
        var builder = new R2dbcCriteriaBuilder(new FilterConditions(), Producto.class)
                .withCondition(new FilterCondition("edad", FilterOperator.IN, "1,2,3"));

        Criteria criteria = builder.build();

        assertSingle(criteria, "edad", Comparator.IN, List.of(1, 2, 3));
    }

    @Test
    void inSobreBooleanosConvierteCadaElemento() {
        var builder = new R2dbcCriteriaBuilder(new FilterConditions(), Producto.class)
                .withCondition(new FilterCondition("activo", FilterOperator.IN, "true,false"));

        Criteria criteria = builder.build();

        assertSingle(criteria, "activo", Comparator.IN, List.of(true, false));
    }

    @Test
    void betweenConvierteAmbosValores() {
        var builder = new R2dbcCriteriaBuilder(new FilterConditions(), Producto.class)
                .withCondition(new FilterCondition("temperaturaMin", FilterOperator.BETWEEN, "0", "10"));

        Criteria criteria = builder.build();

        assertSingle(criteria, "temperaturaMin", Comparator.BETWEEN, Pair.of(0.0, 10.0));
    }

    @Test
    void combinaMultiplesCondicionesConAnd() {
        var builder = new R2dbcCriteriaBuilder(new FilterConditions(), Producto.class)
                .withCondition(new FilterCondition("nombre", FilterOperator.EQ, "Congelados"))
                .withCondition(new FilterCondition("activo", FilterOperator.EQ, "true"));

        Criteria criteria = builder.build();

        assertThat(criteria.isGroup()).isTrue();
        List<CriteriaDefinition> group = criteria.getGroup();
        assertThat(group).hasSize(2);
        assertSimple((Criteria) group.get(0), "nombre", Comparator.EQ, "Congelados");
        assertSimple((Criteria) group.get(1), "activo", Comparator.EQ, true);
    }

    @Test
    void withConditionsAgregaMultiplesCondiciones() {
        var builder = new R2dbcCriteriaBuilder(new FilterConditions(), Producto.class)
                .withCondition(new FilterCondition("nombre", FilterOperator.EQ, "A"))
                .withConditions(List.of(
                        new FilterCondition("activo", FilterOperator.EQ, "true"),
                        new FilterCondition("edad", FilterOperator.GT, "18")));

        Criteria criteria = builder.build();

        assertThat(criteria.isGroup()).isTrue();
        assertThat(criteria.getGroup()).hasSize(3);
    }

    @Test
    void withConditionsAgregaFilterConditions() {
        FilterConditions conditions = new FilterConditions()
                .add(new FilterCondition("edad", FilterOperator.GTE, "18"));

        Criteria criteria = new R2dbcCriteriaBuilder(new FilterConditions(), Producto.class)
                .withCondition(new FilterCondition("nombre", FilterOperator.EQ, "A"))
                .withConditions(conditions)
                .build();

        assertThat(criteria.isGroup()).isTrue();
        assertThat(criteria.getGroup()).hasSize(2);
    }

    // ---- Ergonomia (AbstractFilterBuilder) ----

    @Test
    void withWhenPredicateOmiteNullYPredicadoFalsoYAplicaCuandoPasa() {
        AtomicInteger mapperCalls = new AtomicInteger();

        Criteria criteria = new R2dbcCriteriaBuilder(new FilterConditions(), Producto.class)
                .withWhen((String) null, v -> !v.isBlank(), v -> {
                    mapperCalls.incrementAndGet();
                    return new FilterCondition("nombre", FilterOperator.EQ, v);
                })
                .withWhen("   ", v -> !v.isBlank(), v -> {
                    mapperCalls.incrementAndGet();
                    return new FilterCondition("nombre", FilterOperator.EQ, v);
                })
                .withWhen("Congelados", v -> !v.isBlank(), v -> {
                    mapperCalls.incrementAndGet();
                    return new FilterCondition("nombre", FilterOperator.EQ, v);
                })
                .build();

        assertThat(mapperCalls.get()).isEqualTo(1);
        assertSingle(criteria, "nombre", Comparator.EQ, "Congelados");
    }

    @Test
    void withWhenBooleanoEvaluaSupplierDiferidamente() {
        AtomicBoolean supplierCalled = new AtomicBoolean(false);

        Criteria skipped = new R2dbcCriteriaBuilder()
                .withWhen(false, () -> {
                    supplierCalled.set(true);
                    return new FilterCondition("nombre", FilterOperator.EQ, "X");
                })
                .build();

        assertThat(supplierCalled).isFalse();
        assertThat(skipped).isSameAs(Criteria.empty());

        Criteria applied = new R2dbcCriteriaBuilder()
                .withWhen(true, () -> {
                    supplierCalled.set(true);
                    return new FilterCondition("nombre", FilterOperator.EQ, "X");
                })
                .build();

        assertThat(supplierCalled).isTrue();
        assertSingle(applied, "nombre", Comparator.EQ, "X");
    }

    @Test
    void withGroupVacioEsNoOpYNoVacioAgregaCondiciones() {
        Criteria empty = new R2dbcCriteriaBuilder()
                .withGroup(group -> { /* vacio */ })
                .build();

        assertThat(empty).isSameAs(Criteria.empty());

        Criteria nonEmpty = new R2dbcCriteriaBuilder(new FilterConditions(), Producto.class)
                .withGroup(group -> group
                        .add(new FilterCondition("nombre", FilterOperator.EQ, "A"))
                        .add(new FilterCondition("edad", FilterOperator.GTE, "18")))
                .build();

        assertThat(nonEmpty.isGroup()).isTrue();
        assertThat(nonEmpty.getGroup()).hasSize(2);
        assertSimple((Criteria) nonEmpty.getGroup().get(0), "nombre", Comparator.EQ, "A");
        assertSimple((Criteria) nonEmpty.getGroup().get(1), "edad", Comparator.GTE, 18);
    }

    @Test
    void campoAnidadoLanzaFilterExceptionComoDiferenciaDocumentada() {
        var builder = new R2dbcCriteriaBuilder()
                .withCondition(new FilterCondition("sucursal.nombre", FilterOperator.EQ, "Central"));

        assertThatThrownBy(builder::build)
                .isInstanceOf(FilterException.class)
                .hasMessageContaining("sucursal.nombre")
                .hasMessageContaining("anidado");
    }

    @Test
    void campoInexistenteLanzaFilterException() {
        var builder = new R2dbcCriteriaBuilder(new FilterConditions(), Producto.class)
                .withCondition(new FilterCondition("noExiste", FilterOperator.EQ, "x"));

        assertThatThrownBy(builder::build)
                .isInstanceOf(FilterException.class)
                .hasMessageContaining("noExiste");
    }

    @Test
    void campoNuloFallaAlConstruirLaCondicion() {
        assertThatThrownBy(() -> new FilterCondition(null, FilterOperator.EQ, "x"))
                .isInstanceOf(FilterException.class)
                .extracting(e -> ((FilterException) e).getCode())
                .isEqualTo(FilterErrorCode.INVALID_FIELD);
    }

    @Test
    void conversionInvalidaLanzaFilterException() {
        var builder = new R2dbcCriteriaBuilder(new FilterConditions(), Producto.class)
                .withCondition(new FilterCondition("temperaturaMin", FilterOperator.GT, "no-numero"));

        assertThatThrownBy(builder::build)
                .isInstanceOf(FilterException.class)
                .hasMessageContaining("temperaturaMin");
    }

    // ---- FilterExpression: OR / NOT / agrupaciones ----

    @Test
    void orConDosHojasGeneraGrupoOr() {
        var builder = new R2dbcCriteriaBuilder(new FilterConditions(), Producto.class)
                .withExpression(FilterExpression.or(
                        cond("nombre", FilterOperator.EQ, "A"),
                        cond("activo", FilterOperator.EQ, "true")));

        Criteria criteria = builder.build();

        assertThat(criteria.isGroup()).isTrue();
        assertThat(criteria.getCombinator()).isEqualTo(Combinator.OR);
        assertThat(criteria.getGroup()).hasSize(1);
        assertSimple((Criteria) criteria.getGroup().get(0), "activo", Comparator.EQ, true);
        assertSimple((Criteria) criteria.getPrevious(), "nombre", Comparator.EQ, "A");
    }

    @Test
    void andVacioConExpresionEsCriteriaVacio() {
        Criteria criteria = new R2dbcCriteriaBuilder()
                .withExpression(FilterExpression.and())
                .build();

        assertThat(criteria).isSameAs(Criteria.empty());
    }

    @Test
    void orVacioNoTieneRepresentacion() {
        var builder = new R2dbcCriteriaBuilder()
                .withExpression(FilterExpression.or());

        assertThatThrownBy(builder::build)
                .isInstanceOf(FilterException.class)
                .extracting(e -> ((FilterException) e).getCode())
                .isEqualTo(FilterErrorCode.UNSUPPORTED_EXPRESSION);
    }

    @Test
    void withFilterableRechazaCampoNoFiltrable() {
        var builder = new R2dbcCriteriaBuilder()
                .withFilterable(ProductoFiltrable.class)
                .equalTo("secreto", "x");

        assertThatThrownBy(builder::build)
                .isInstanceOf(FilterException.class)
                .extracting(e -> ((FilterException) e).getCode())
                .isEqualTo(FilterErrorCode.INVALID_FIELD);
    }

    @Test
    void withFilterableRechazaOperadorNoPermitido() {
        var builder = new R2dbcCriteriaBuilder()
                .withFilterable(ProductoFiltrable.class)
                .greaterThan("edad", "18");

        assertThatThrownBy(builder::build)
                .isInstanceOf(FilterException.class)
                .extracting(e -> ((FilterException) e).getCode())
                .isEqualTo(FilterErrorCode.INVALID_OPERATOR);
    }

    @Test
    void constructorConClaseAplicaAllowlistStrictPorDefecto() {
        var builder = new R2dbcCriteriaBuilder(ProductoFiltrable.class)
                .equalTo("secreto", "x");

        assertThatThrownBy(builder::build)
                .isInstanceOf(FilterException.class)
                .extracting(e -> ((FilterException) e).getCode())
                .isEqualTo(FilterErrorCode.INVALID_FIELD);
    }

    @Table("productos")
    @FilterMode(FilterPolicy.OPEN)
    static class ProductoAbierto {
        String libre;
        @NotFilterable
        String bloqueado;
    }

    @Test
    void constructorConModeloOpenPermiteLibreYRechazaNotFilterable() {
        var permitido = new R2dbcCriteriaBuilder(ProductoAbierto.class)
                .equalTo("libre", "x");

        assertSingle(permitido.build(), "libre", Comparator.EQ, "x");

        var bloqueado = new R2dbcCriteriaBuilder(ProductoAbierto.class)
                .policy(FilterPolicy.OPEN)
                .equalTo("bloqueado", "x");

        assertThatThrownBy(bloqueado::build)
                .isInstanceOf(FilterException.class)
                .extracting(e -> ((FilterException) e).getCode())
                .isEqualTo(FilterErrorCode.INVALID_FIELD);
    }

    @Test
    void notDeHojaInvierteElComparador() {
        var builder = new R2dbcCriteriaBuilder(new FilterConditions(), Producto.class)
                .withExpression(FilterExpression.not(cond("edad", FilterOperator.GT, "18")));

        assertSingle(builder.build(), "edad", Comparator.LTE, 18);
    }

    @Test
    void notDeIsNullEsIsNotNull() {
        var builder = new R2dbcCriteriaBuilder()
                .withExpression(FilterExpression.not(cond("descripcion", FilterOperator.IS_NULL, null)));

        assertSingle(builder.build(), "descripcion", Comparator.IS_NOT_NULL, null);
    }

    @Test
    void notDeAndEsOrDeHojasNegadas() {
        var builder = new R2dbcCriteriaBuilder(new FilterConditions(), Producto.class)
                .withExpression(FilterExpression.not(FilterExpression.and(
                        cond("nombre", FilterOperator.EQ, "A"),
                        cond("edad", FilterOperator.GTE, "18"))));

        Criteria criteria = builder.build();

        assertThat(criteria.isGroup()).isTrue();
        assertThat(criteria.getCombinator()).isEqualTo(Combinator.OR);
        assertSimple((Criteria) criteria.getGroup().get(0), "edad", Comparator.LT, 18);
        assertSimple((Criteria) criteria.getPrevious(), "nombre", Comparator.NEQ, "A");
    }

    @Test
    void notDeOrEsAndDeHojasNegadas() {
        var builder = new R2dbcCriteriaBuilder()
                .withExpression(FilterExpression.not(FilterExpression.or(
                        cond("nombre", FilterOperator.EQ, "A"),
                        cond("activo", FilterOperator.EQ, "true"))));

        Criteria criteria = builder.build();

        assertThat(criteria.isGroup()).isTrue();
        assertThat(criteria.getGroup()).hasSize(2);
        assertSimple((Criteria) criteria.getGroup().get(0), "nombre", Comparator.NEQ, "A");
        assertSimple((Criteria) criteria.getGroup().get(1), "activo", Comparator.NEQ, "true");
    }

    @Test
    void dobleNegacionVuelveAlComparadorOriginal() {
        var builder = new R2dbcCriteriaBuilder(new FilterConditions(), Producto.class)
                .withExpression(FilterExpression.not(
                        FilterExpression.not(cond("edad", FilterOperator.GTE, "18"))));

        assertSingle(builder.build(), "edad", Comparator.GTE, 18);
    }

    @Test
    void notDeInEsNotIn() {
        var builder = new R2dbcCriteriaBuilder(new FilterConditions(), Producto.class)
                .withExpression(FilterExpression.not(cond("id", FilterOperator.IN, "1,2")));

        assertSingle(builder.build(), "id", Comparator.NOT_IN, List.of(1L, 2L));
    }

    @Test
    void condicionesMasExpresionSeCombinanConAnd() {
        var builder = new R2dbcCriteriaBuilder(new FilterConditions(), Producto.class)
                .withCondition(new FilterCondition("nombre", FilterOperator.EQ, "A"))
                .withExpression(FilterExpression.or(
                        cond("edad", FilterOperator.GT, "18"),
                        cond("activo", FilterOperator.EQ, "true")));

        Criteria criteria = builder.build();

        assertThat(criteria.isGroup()).isTrue();
        assertThat(criteria.getGroup()).hasSize(2);
        assertSimple((Criteria) criteria.getGroup().get(0), "nombre", Comparator.EQ, "A");

        Criteria orGroup = (Criteria) criteria.getGroup().get(1);
        assertThat(orGroup.getCombinator()).isEqualTo(Combinator.OR);
    }

    @Test
    void expresionAnidadaOrDentroDeAnd() {
        var builder = new R2dbcCriteriaBuilder(new FilterConditions(), Producto.class)
                .withExpression(FilterExpression.and(
                        FilterExpression.or(
                                cond("nombre", FilterOperator.EQ, "A"),
                                cond("nombre", FilterOperator.EQ, "B")),
                        cond("edad", FilterOperator.GTE, "18")));

        Criteria criteria = builder.build();

        assertThat(criteria.isGroup()).isTrue();
        assertThat(criteria.getGroup()).hasSize(2);

        Criteria orGroup = (Criteria) criteria.getGroup().get(0);
        assertThat(orGroup.getCombinator()).isEqualTo(Combinator.OR);
        assertSimple((Criteria) criteria.getGroup().get(1), "edad", Comparator.GTE, 18);
    }
}