package io.github.roony11_1.specification.r2dbc;

import io.github.roony11_1.specification.core.FilterCondition;
import io.github.roony11_1.specification.core.FilterConditions;
import io.github.roony11_1.specification.core.FilterException;
import io.github.roony11_1.specification.core.FilterOperator;

import org.junit.jupiter.api.Test;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Column;
import org.springframework.data.relational.core.mapping.Table;
import org.springframework.data.relational.core.query.Criteria;
import org.springframework.data.relational.core.query.CriteriaDefinition;
import org.springframework.data.relational.core.query.CriteriaDefinition.Comparator;
import org.springframework.data.util.Pair;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class R2dbcCriteriaBuilderTest {

    @Table("productos")
    static class Producto {
        @Id
        private Long id;
        private String nombre;
        private Double temperaturaMin;
        private Boolean activo;
        private Integer edad;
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
    void likeConValorNuloGeneraWildcardsVacios() {
        var builder = new R2dbcCriteriaBuilder()
                .withCondition(new FilterCondition("nombre", FilterOperator.LIKE, null));

        assertSingle(builder.build(), "nombre", Comparator.LIKE, "%%");
    }

    @Test
    void ilikeGeneraCriteriaCaseInsensitive() {
        var builder = new R2dbcCriteriaBuilder()
                .withCondition(new FilterCondition("nombre", FilterOperator.ILIKE, "Ric"));

        Criteria criteria = builder.build();

        assertSimple(criteria, "nombre", Comparator.LIKE, "%Ric%", true);
    }

    @Test
    void ilikeConValorNuloGeneraWildcardsVaciosCaseInsensitive() {
        var builder = new R2dbcCriteriaBuilder()
                .withCondition(new FilterCondition("nombre", FilterOperator.ILIKE, null));

        Criteria criteria = builder.build();

        assertSimple(criteria, "nombre", Comparator.LIKE, "%%", true);
    }

    @Test
    void inConvierteCadaElementoDeLaLista() {
        var builder = new R2dbcCriteriaBuilder(new FilterConditions(), Producto.class)
                .withCondition(new FilterCondition("id", FilterOperator.IN, "1,2,3"));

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
    void campoNuloOLanzaFilterException() {
        var builder = new R2dbcCriteriaBuilder()
                .withCondition(new FilterCondition(null, FilterOperator.EQ, "x"));

        assertThatThrownBy(builder::build)
                .isInstanceOf(FilterException.class);
    }

    @Test
    void conversionInvalidaLanzaFilterException() {
        var builder = new R2dbcCriteriaBuilder(new FilterConditions(), Producto.class)
                .withCondition(new FilterCondition("temperaturaMin", FilterOperator.GT, "no-numero"));

        assertThatThrownBy(builder::build)
                .isInstanceOf(FilterException.class)
                .hasMessageContaining("temperaturaMin");
    }
}