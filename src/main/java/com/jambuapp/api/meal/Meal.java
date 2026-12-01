package com.jambuapp.api.meal;

import java.math.*;
import java.time.*;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import com.jambuapp.api.comum.RegraNegocioException;
import com.jambuapp.api.usuario.Usuario;
import com.jambuapp.api.restaurante.Restaurante;
import jakarta.persistence.*;

@Entity
@Table(name = "meals")
public class Meal {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @Version
    private long versao;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private Usuario autor;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private Restaurante restaurante;
    @OneToMany(mappedBy = "meal", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("ordem ASC")
    private List<Dish> dishes = new ArrayList<>();
    @Column(length = 10000)
    private String review;
    /** Fora do contrato desde 01/12 (decisão 2); a coluna fica (NOT NULL DEFAULT false) para não apagar dados. */
    @Column(nullable = false)
    private boolean comeriaNovamente;
    /** User's Choice: um prato desta Meal, ou nenhum. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "choice_dish_id")
    private Dish choice;
    /** Marcas da crítica, já validadas (MarcaReview.validar); a marca "dish" guarda a posição do prato. */
    @Convert(converter = MarcaReview.ConversorJson.class)
    @org.hibernate.annotations.ColumnTransformer(write = "?::jsonb")
    @Column(name = "review_marcas", nullable = false, columnDefinition = "jsonb")
    private List<MarcaReview.Gravada> marcas = List.of();
    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private Modalidade modalidade;
    @Column(nullable = false)
    private LocalDate dataRefeicao;
    @Column(nullable = false)
    private Instant publicadaEm;
    private Instant editadaEm;
    private Instant excluidaEm;
    protected Meal() {}
    public Meal(Usuario autor, Restaurante restaurante, MealRequest request, List<MarcaReview.Gravada> marcas,
            Instant agora, LocalDate data) {
        this.autor = autor;
        this.publicadaEm = agora;
        if (request.dishes().stream().anyMatch(d -> d.id() != null))
            throw RegraNegocioException.invalido("Dishes novos não recebem ID do cliente.");
        aplicar(restaurante, request, marcas, data);
    }
    public void editar(Restaurante restaurante, MealRequest request, List<MarcaReview.Gravada> marcas, Instant agora,
            LocalDate data) {
        if (request.versao() == null || request.versao() != versao)
            throw RegraNegocioException.conflito("Informe a versão atual da Meal para editar.");
        aplicar(restaurante, request, marcas, data);
        // Garante alteração do agregado mesmo quando somente um Dish mudou ou o Clock foi fixado.
        editadaEm = editadaEm == null || agora.isAfter(editadaEm) ? agora : editadaEm.plusNanos(1000);
    }
    /** marcas: já validadas contra a crítica e os pratos deste pedido (MealService). */
    private void aplicar(Restaurante restaurante, MealRequest request, List<MarcaReview.Gravada> marcas, LocalDate data) {
        if (request.dishes() == null || request.dishes().isEmpty())
            throw RegraNegocioException.invalido("A Meal precisa de pelo menos um Dish.");
        var existentes = dishes.stream().collect(Collectors.toMap(Dish::getId, Function.identity()));
        Set<UUID> recebidos = new HashSet<>();
        List<Dish> proximos = new ArrayList<>();
        for (var item : request.dishes()) {
            if (item.id() == null) proximos.add(new Dish(this, item));
            else {
                var dish = existentes.get(item.id());
                if (dish == null || !recebidos.add(item.id()))
                    throw RegraNegocioException.invalido("ID de Dish repetido ou pertencente a outra Meal.");
                dish.atualizar(item);
                proximos.add(dish);
            }
        }
        dishes.stream().filter(d -> !proximos.contains(d)).forEach(Dish::desassociar);
        dishes.clear();
        dishes.addAll(proximos);
        for (int i = 0; i < dishes.size(); i++) dishes.get(i).ordenar(i);
        this.restaurante = restaurante;
        this.review = request.review();
        Integer escolhido = request.choiceDishIndex();
        if (escolhido != null && (escolhido < 0 || escolhido >= dishes.size()))
            throw RegraNegocioException.invalido("Escolha um dos pratos da publicação para o selo.");
        this.choice = escolhido == null ? null : dishes.get(escolhido);
        this.marcas = List.copyOf(marcas);
        this.modalidade = request.modalidade();
        this.dataRefeicao = data;
    }
    @Transient
    public BigDecimal getNotaOverall() {
        return dishes.stream().map(Dish::getNota).reduce(BigDecimal.ZERO, BigDecimal::add)
                .divide(BigDecimal.valueOf(dishes.size()), 2, RoundingMode.HALF_UP);
    }
    public void excluir(Instant em) { excluidaEm = em; }
    public UUID getId() { return id; }
    public long getVersao() { return versao; }
    public Usuario getAutor() { return autor; }
    public Restaurante getRestaurante() { return restaurante; }
    public List<Dish> getDishes() { return Collections.unmodifiableList(dishes); }
    public String getReview() { return review; }
    public Dish getChoice() { return choice; }
    public List<MarcaReview.Gravada> getMarcas() { return marcas; }
    public Modalidade getModalidade() { return modalidade; }
    public LocalDate getDataRefeicao() { return dataRefeicao; }
    public Instant getPublicadaEm() { return publicadaEm; }
    public Instant getEditadaEm() { return editadaEm; }
    public Instant getExcluidaEm() { return excluidaEm; }
}
