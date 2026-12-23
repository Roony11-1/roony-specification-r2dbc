package io.github.roony11_1.specification.r2dbc;

import io.github.roony11_1.specification.core.filter.FilterCondition;
import io.github.roony11_1.specification.core.filter.FilterConditions;
import io.github.roony11_1.specification.core.filter.FilterMode;
import io.github.roony11_1.specification.core.filter.FilterOperator;
import io.github.roony11_1.specification.core.filter.FilterPolicy;

import org.junit.jupiter.api.Test;
import org.springframework.data.annotation.Id;
import org.springframework.data.r2dbc.mapping.R2dbcMappingContext;
import org.springframework.data.relational.core.mapping.Column;
import org.springframework.data.relational.core.mapping.RelationalPersistentEntity;
import org.springframework.data.relational.core.mapping.Table;
import org.springframework.data.relational.core.query.Criteria;
import org.springframework.data.relational.core.query.CriteriaDefinition.Comparator;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class R2dbcMappingTest {

    @Table("usuarios")
    @FilterMode(FilterPolicy.OPEN)
    static class Usuario {
        @Id
        private Long id;

        @Column("nombre_completo")
        private String nombre;

        private Integer edad;

        private LocalDate fechaAlta;
    }

    private final R2dbcMappingContext context = new R2dbcMappingContext();

    @Test
    void mapperRespetaLaAnotacionColumn() {
        RelationalPersistentEntity<?> entity = context.getRequiredPersistentEntity(Usuario.class);

        assertThat(entity.getRequiredPersistentProperty("nombre").getColumnName().getReference())
                .isEqualTo("nombre_completo");
    }

    @Test
    void mapperAplicaNamingStrategyCamelCaseASnakeCase() {
        RelationalPersistentEntity<?> entity = context.getRequiredPersistentEntity(Usuario.class);

        assertThat(entity.getRequiredPersistentProperty("fechaAlta").getColumnName().getReference())
                .isEqualTo("fecha_alta");
        assertThat(entity.getRequiredPersistentProperty("edad").getColumnName().getReference())
                .isEqualTo("edad");
    }

    @Test
    void mapperMantieneElNombreDeTabla() {
        RelationalPersistentEntity<?> entity = context.getRequiredPersistentEntity(Usuario.class);

        assertThat(entity.getTableName().getReference()).isEqualTo("usuarios");
    }

    @Test
    void builderMantieneElNombreDePropiedadJavaEnElCriteria() {
        FilterConditions conditions = new FilterConditions()
                .add(new FilterCondition("nombre", FilterOperator.EQ, "Ricardo"));

        Criteria criteria = new R2dbcCriteriaBuilder(conditions, Usuario.class).build();

        assertThat(criteria.getColumn().getReference()).isEqualTo("nombre");
    }

    @Test
    void builderConEntityTypeConvierteSegunElTipoDeLaPropiedad() {
        Criteria criteria = new R2dbcCriteriaBuilder(new FilterConditions(), Usuario.class)
                .withCondition(new FilterCondition("id", FilterOperator.EQ, "5"))
                .build();

        assertThat(criteria.getComparator()).isEqualTo(Comparator.EQ);
        assertThat(criteria.getValue()).isEqualTo(5L);
    }

    @Test
    void builderConEntityTypeConvierteFechas() {
        Criteria criteria = new R2dbcCriteriaBuilder(new FilterConditions(), Usuario.class)
                .withCondition(new FilterCondition("fechaAlta", FilterOperator.GTE, "2026-01-01"))
                .build();

        assertThat(criteria.getComparator()).isEqualTo(Comparator.GTE);
        assertThat(criteria.getValue()).isEqualTo(LocalDate.parse("2026-01-01"));
    }

    @Test
    void builderConEntityTypeConvierteEnteros() {
        Criteria criteria = new R2dbcCriteriaBuilder(new FilterConditions(), Usuario.class)
                .withCondition(new FilterCondition("edad", FilterOperator.BETWEEN, "18", "65"))
                .build();

        assertThat(criteria.getComparator()).isEqualTo(Comparator.BETWEEN);
        assertThat(criteria.getValue()).isEqualTo(org.springframework.data.util.Pair.of(18, 65));
    }
}