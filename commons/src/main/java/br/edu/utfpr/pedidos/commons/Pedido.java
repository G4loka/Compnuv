package br.edu.utfpr.pedidos.commons;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public class Pedido {

    private String id;
    private int codigo;
    private String produto;
    private int quantidade;
    private BigDecimal valor;
    private StatusPedido status;
    private String criadoEm;
    private String atualizadoEm;

    public Pedido() {
    }

    public static Pedido novo(int codigo, String produto, int quantidade, BigDecimal valor) {
        Pedido p = new Pedido();
        p.id = UUID.randomUUID().toString();
        p.codigo = codigo;
        p.produto = produto;
        p.quantidade = quantidade;
        p.valor = valor;
        p.status = StatusPedido.CRIADO;
        p.criadoEm = Instant.now().toString();
        return p;
    }

    public void alterarStatus(StatusPedido novoStatus) {
        this.status = novoStatus;
        this.atualizadoEm = Instant.now().toString();
    }

    public void validar() {
        if (id == null || id.isBlank()) throw new PayloadInvalidoException("campo 'id' ausente");
        if (produto == null || produto.isBlank()) throw new PayloadInvalidoException("campo 'produto' ausente");
        if (quantidade <= 0) throw new PayloadInvalidoException("campo 'quantidade' deve ser maior que zero");
        if (valor == null || valor.signum() < 0) throw new PayloadInvalidoException("campo 'valor' invalido");
        if (status == null) throw new PayloadInvalidoException("campo 'status' ausente");
    }

    public BigDecimal getValorTotal() {
        return valor.multiply(BigDecimal.valueOf(quantidade));
    }

    public String getId() { return id; }
    public int getCodigo() { return codigo; }
    public String getProduto() { return produto; }
    public int getQuantidade() { return quantidade; }
    public BigDecimal getValor() { return valor; }
    public StatusPedido getStatus() { return status; }
    public String getCriadoEm() { return criadoEm; }
    public String getAtualizadoEm() { return atualizadoEm; }

    @Override
    public boolean equals(Object o) {
        return o instanceof Pedido other && Objects.equals(id, other.id);
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(id);
    }

    @Override
    public String toString() {
        return "Pedido[id=" + id + ", codigo=" + codigo + ", produto=" + produto
                + ", quantidade=" + quantidade + ", valor=" + valor + ", status=" + status + "]";
    }
}
