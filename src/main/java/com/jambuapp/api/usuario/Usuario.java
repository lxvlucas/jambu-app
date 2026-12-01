package com.jambuapp.api.usuario;

import java.time.Instant;
import java.util.Locale;
import java.util.UUID;
import jakarta.persistence.*;

@Entity
@Table(name = "usuarios")
public class Usuario {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @Column(nullable = false, unique = true, length = 30)
    private String username;
    @Column(nullable = false, unique = true, length = 254)
    private String email;
    @Column(nullable = false, length = 60)
    private String nome;
    @Column(nullable = false, length = 160)
    private String bio = "";
    @Column(nullable = false, length = 255)
    private String senhaHash;
    @Column(nullable = false)
    private Instant criadoEm;
    protected Usuario() {}
    public Usuario(String username, String email, String nome, String senhaHash, Instant criadoEm) {
        atualizar(username, email, nome, "");
        this.senhaHash = senhaHash;
        this.criadoEm = criadoEm;
    }
    /** nome e bio guardam a grafia da pessoa (só sem espaços nas pontas); bio nula vira vazia. */
    public void atualizar(String username, String email, String nome, String bio) {
        this.username = normalizar(username);
        this.email = normalizar(email);
        this.nome = nome.strip();
        this.bio = bio == null ? "" : bio.strip();
    }
    public static String normalizar(String texto) { return texto.strip().toLowerCase(Locale.ROOT); }
    public UUID getId() { return id; }
    public String getUsername() { return username; }
    public String getEmail() { return email; }
    public String getNome() { return nome; }
    public String getBio() { return bio; }
    public String getSenhaHash() { return senhaHash; }
}
