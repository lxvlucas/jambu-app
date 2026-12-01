package com.jambuapp.api;

import static org.assertj.core.api.Assertions.*;
import java.sql.*;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;

class MigracaoNomeSemCelularTest {
    @Test void v20DaNomeProvisorioBioVaziaEApagaOCelular() throws Exception {
        // Decisão 4 (01/12): cadastro pede nome e o celular sai do banco. Contas antigas ficam com nome = username.
        String url = System.getenv("JAMBU_TEST_DB_URL"), usuario = System.getenv("JAMBU_TEST_DB_USER"), senha = System.getenv("JAMBU_TEST_DB_PASSWORD");
        String schema = "nome_" + UUID.randomUUID().toString().replace("-", "");
        Flyway.configure().dataSource(url, usuario, senha).schemas(schema).defaultSchema(schema)
                .locations("classpath:db/migration").target("19").load().migrate();
        try (var conexao = DriverManager.getConnection(url, usuario, senha); var sql = conexao.createStatement()) {
            conexao.setSchema(schema);
            sql.execute("""
                insert into usuarios(id, username, email, celular, senha_hash, criado_em)
                values ('20000000-0000-0000-0000-000000000001','antiga','antiga@example.test','98999999999','hash',now());
                """);
            // Alvo fixo na V20: o teste cobre a passagem V19 → V20 e não deve quebrar a cada migração nova.
            var flyway = Flyway.configure().dataSource(url, usuario, senha).schemas(schema).defaultSchema(schema)
                    .locations("classpath:db/migration").target("20").load();
            assertThat(flyway.migrate().migrationsExecuted).isEqualTo(1);
            try (var r = sql.executeQuery("select nome, bio from usuarios")) {
                assertThat(r.next()).isTrue();
                assertThat(r.getString("nome")).isEqualTo("antiga");
                assertThat(r.getString("bio")).isEmpty();
            }
            try (var r = sql.executeQuery("""
                    select count(*) from information_schema.columns
                    where table_schema = '%s' and table_name = 'usuarios' and column_name = 'celular'""".formatted(schema))) {
                r.next();
                assertThat(r.getInt(1)).isZero();
            }
            assertThatThrownBy(() -> sql.execute("update usuarios set nome = '   '")).isInstanceOf(SQLException.class);
        }
    }
}
