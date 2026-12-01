package com.jambuapp.api;

import static org.assertj.core.api.Assertions.*;
import java.sql.*;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;

class MigracaoFotoPorPratoTest {
    @Test void v21LevaAKesimaFotoDoPostParaOKesimoPratoESemApagarAsQueSobram() throws Exception {
        // Decisão 1 (01/12, revê a V18): foto por prato. Post antigo com 3 fotos e 2 pratos: prato 1 = foto 1,
        // prato 2 = foto 2; a foto 3 continua no post, sem prato.
        String url = System.getenv("JAMBU_TEST_DB_URL"), usuario = System.getenv("JAMBU_TEST_DB_USER"), senha = System.getenv("JAMBU_TEST_DB_PASSWORD");
        String schema = "prato_" + UUID.randomUUID().toString().replace("-", "");
        Flyway.configure().dataSource(url, usuario, senha).schemas(schema).defaultSchema(schema)
                .locations("classpath:db/migration").target("20").load().migrate();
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
                insert into dishes(id, meal_id, ordem, nome, nota) values
                ('40000000-0000-0000-0000-000000000002','30000000-0000-0000-0000-000000000001',1,'Segundo',5.0),
                ('40000000-0000-0000-0000-000000000001','30000000-0000-0000-0000-000000000001',0,'Primeiro',4.0);
                insert into fotos(id, autor_id, chave_arquivo, chave_miniatura, hash_conteudo, largura, altura, tamanho_bytes,
                                  tamanho_miniatura_bytes, status, atual, criada_em, atualizada_em)
                select ('50000000-0000-0000-0000-00000000000' || n)::uuid, '20000000-0000-0000-0000-000000000001',
                       'fotos/' || n || '/principal.jpg', 'fotos/' || n || '/miniatura.jpg', repeat('a', 64), 600, 800, 1000, 100,
                       'APROVADA', true, now(), now()
                from generate_series(1, 3) n;
                insert into fotos_meal(id, meal_id, ordem) values
                ('50000000-0000-0000-0000-000000000003','30000000-0000-0000-0000-000000000001',3),
                ('50000000-0000-0000-0000-000000000001','30000000-0000-0000-0000-000000000001',1),
                ('50000000-0000-0000-0000-000000000002','30000000-0000-0000-0000-000000000001',2);
                """);
            // Alvo fixo na V21: o teste cobre a passagem V20 → V21 e não deve quebrar a cada migração nova.
            var flyway = Flyway.configure().dataSource(url, usuario, senha).schemas(schema).defaultSchema(schema)
                    .locations("classpath:db/migration").target("21").load();
            assertThat(flyway.migrate().migrationsExecuted).isEqualTo(1);
            try (var r = sql.executeQuery("select nome, foto_id from dishes order by ordem")) {
                r.next(); assertThat(r.getString("foto_id")).isEqualTo("50000000-0000-0000-0000-000000000001");
                r.next(); assertThat(r.getString("foto_id")).isEqualTo("50000000-0000-0000-0000-000000000002");
            }
            try (var r = sql.executeQuery("select count(*) from fotos_meal where meal_id is not null")) {
                r.next(); assertThat(r.getInt(1)).isEqualTo(3);
            }
            assertThatThrownBy(() -> sql.execute(
                    "update dishes set foto_id = '50000000-0000-0000-0000-000000000001' where nome = 'Segundo'"))
                    .isInstanceOf(SQLException.class);
        }
    }
}
