package com.luaspets.config;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.util.List;
import java.util.Locale;

import javax.sql.DataSource;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Hibernate 7 mapea un {@code @Enumerated(EnumType.STRING)} en MySQL como una
 * columna nativa {@code enum('PENDIENTE','CONFIRMADO','ENTREGADO')}, y
 * {@code ddl-auto=update} nunca altera el tipo de una columna existente. Al
 * agregar {@code EstadoPedido.CANCELADO}, cualquier base creada antes
 * rechazaria ese valor ("Data truncated for column 'estado'").
 *
 * <p>Este paso convierte {@code pedido.estado} a {@code VARCHAR(20)} (lo mismo
 * que ahora declara la entidad con {@code @JdbcTypeCode(SqlTypes.VARCHAR)}) una
 * sola vez: es idempotente, solo actua en MySQL cuando la columna sigue siendo
 * de tipo enum y conserva los valores existentes. Corre antes de los seeders.
 */
@Component
@Order(5)
public class PedidoEstadoColumnMigration implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(PedidoEstadoColumnMigration.class);

    private final DataSource dataSource;
    private final JdbcTemplate jdbcTemplate;

    public PedidoEstadoColumnMigration(DataSource dataSource) {
        this.dataSource = dataSource;
        this.jdbcTemplate = new JdbcTemplate(dataSource);
    }

    @Override
    public void run(String... args) {
        try {
            if (!esMySql()) {
                return;
            }
            List<String> tipos = jdbcTemplate.queryForList(
                    "SELECT DATA_TYPE FROM information_schema.COLUMNS "
                            + "WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'pedido' AND COLUMN_NAME = 'estado'",
                    String.class);
            if (tipos.isEmpty() || !"enum".equalsIgnoreCase(tipos.get(0))) {
                return;
            }
            jdbcTemplate.execute("ALTER TABLE pedido MODIFY COLUMN estado VARCHAR(20) NOT NULL");
            log.info("Columna pedido.estado migrada de ENUM a VARCHAR(20) para admitir CANCELADO");
        } catch (Exception e) {
            // No debe impedir el arranque: en el peor caso solo fallaria cancelar
            // un pedido, y el error quedaria registrado para corregirlo a mano.
            log.error("No se pudo migrar la columna pedido.estado a VARCHAR", e);
        }
    }

    private boolean esMySql() throws Exception {
        try (Connection connection = dataSource.getConnection()) {
            DatabaseMetaData metaData = connection.getMetaData();
            return metaData.getDatabaseProductName().toLowerCase(Locale.ROOT).contains("mysql");
        }
    }
}
