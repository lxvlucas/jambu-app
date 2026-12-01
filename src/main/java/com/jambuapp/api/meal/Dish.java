package com.jambuapp.api.meal;

import java.math.BigDecimal;
import java.util.UUID;
import com.jambuapp.api.comum.RegraNegocioException;
import jakarta.persistence.*;

@Entity
@Table(name = "dishes")
public class Dish {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private Meal meal;
    @Column(nullable = false, length = 150)
    private String nome;
    @Column(nullable = false, precision = 2, scale = 1)
    private BigDecimal nota;
    @Column(nullable = false)
    private int ordem;
    /** Marcação "comeria de novo": desmarcado (false) não quer dizer "não comeria". */
    @Column(nullable = false)
    private boolean comeriaNovamente;
    @Column(precision = 8, scale = 2)
    private BigDecimal preco;
    /** Foto do prato (V21); nula só em posts antigos com menos fotos que pratos. */
    @Column(name = "foto_id")
    private UUID fotoId;
    protected Dish() {}
    Dish(Meal meal, DishRequest item) {
        this.meal = meal;
        atualizar(item);
    }
    public void atualizar(DishRequest item) {
        if (item.nome() == null || item.nome().isBlank() || item.nome().strip().length() > 150)
            throw RegraNegocioException.invalido("Informe um nome de Dish com até 150 caracteres.");
        validarNota(item.nota());
        if (item.preco() != null && item.preco().signum() < 0) throw RegraNegocioException.invalido("Preço não pode ser negativo.");
        this.nome = item.nome().strip();
        this.nota = item.nota();
        this.comeriaNovamente = Boolean.TRUE.equals(item.comeriaNovamente());
        this.preco = item.preco();
        this.fotoId = item.fotoId();
    }
    public static void validarNota(BigDecimal nota) {
        if (nota == null || nota.compareTo(new BigDecimal("0.5")) < 0 || nota.compareTo(new BigDecimal("5")) > 0
                || nota.remainder(new BigDecimal("0.5")).signum() != 0)
            throw RegraNegocioException.invalido("Nota deve estar entre 0,5 e 5, em passos de 0,5.");
    }
    void desassociar() { this.meal = null; }
    void ordenar(int ordem) { this.ordem = ordem; }
    public Meal getMeal() { return meal; }
    public UUID getFotoId() { return fotoId; }
    public UUID getId() { return id; }
    public String getNome() { return nome; }
    public BigDecimal getNota() { return nota; }
    public boolean getComeriaNovamente() { return comeriaNovamente; }
    public BigDecimal getPreco() { return preco; }
}
