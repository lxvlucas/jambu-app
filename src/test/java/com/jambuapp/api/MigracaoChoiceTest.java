package com.jambuapp.api;

import static org.assertj.core.api.Assertions.*;
import java.sql.*;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;

class MigracaoChoiceTest {
    @Test void v22DeixaPostsAntigosSemChoiceESemMarcas() throws Exception {
        // Decisões 7 e 8 (01/12): Choice e marcas da crítica. Só colunas novas: nada muda nos posts antigos.
        String url = System.getenv("JAMBU_TEST_DB_URL"), usuario = System.getenv("JAMBU_TEST_DB_USER"), senha = System.getenv("JAMBU_TEST_DB_PASSWORD");
        String schema = "choice_" + UUID.randomUUID().toString().replace("-", "");
        Flyway.configure().dataSource(url, usuario, senha).schemas(schema).defaultSchema(schema)
                .locations("classpath:db/migration").target("21").load().migrate();
        try (var conexao = DriverManager.getConnection(url, usuario, senha); var sql = conexao.createStatement()) {
            conexao.setSchema(schema);
            sql.execute("""
                insert into usuarios(id, username, email, nome, senha_hash, criado_em)
                values ('20000000-0000-0000-0000-000000000001','autor','autor@example.test','Autor','hash',now());
                insert into restaurantes(id,nome,nome_normalizado,latitude,longitude,categoria,origem,situacao)
                values ('10000000-0000-0000-0000-000000000001','Local','local',-2.53,-44.30,'RESTAURANTE','USUARIO','PROVISORIO');
                insert into meals(id, autor_id, restaurante_id, comeria_novamente, data_refeicao, publicada_em)
                values ('30000000-0000-0000-0000-000000000001','20000000-0000-0000-0000-000000000001',
                        '10000000-0000-0000-0000-000000000001',false,'2026-10-20',now());
                """);
            // Alvo fixo na V22: o teste cobre a passagem V21 → V22 e não deve quebrar a cada migração nova.
            var flyway = Flyway.configure().dataSource(url, usuario, senha).schemas(schema).defaultSchema(schema)
                    .locations("classpath:db/migration").target("22").load();
            assertThat(flyway.migrate().migrationsExecuted).isEqualTo(1);
            try (var r = sql.executeQuery("select choice_dish_id, review_marcas from meals")) {
                assertThat(r.next()).isTrue();
                assertThat(r.getObject("choice_dish_id")).isNull();
                assertThat(r.getString("review_marcas")).isEqualTo("[]");
            }
            // O Choice só aponta para prato que existe (conferido no commit).
            conexao.setAutoCommit(false);
            sql.execute("update meals set choice_dish_id = '40000000-0000-0000-0000-000000000009'");
            assertThatThrownBy(conexao::commit).isInstanceOf(SQLException.class);
            conexao.rollback();
        }
    }
}
