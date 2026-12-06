package br.edu.utfpr.pedidos.sistemalogistica;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import br.edu.utfpr.pedidos.commons.ConsumidorSqs;
import br.edu.utfpr.pedidos.commons.Filas;
import br.edu.utfpr.pedidos.commons.Pedido;
import br.edu.utfpr.pedidos.commons.PedidoJson;
import br.edu.utfpr.pedidos.commons.SqsClientFactory;
import br.edu.utfpr.pedidos.commons.StatusPedido;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.Message;

public class SistemaLogisticaApp {

    private static final Logger logger = LoggerFactory.getLogger(SistemaLogisticaApp.class);
    private static final int MAX_IDS_EM_MEMORIA = 10_000;

    private static final Set<String> despachados = Collections.newSetFromMap(
            new LinkedHashMap<String, Boolean>() {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Boolean> eldest) {
                    return size() > MAX_IDS_EM_MEMORIA;
                }
            });

    public static void main(String[] args) {
        logger.info("=== Sistema de Logistica iniciado ===");

        try (SqsClient sqs = SqsClientFactory.criar()) {
            String urlAprovados = SqsClientFactory.obterUrlFila(sqs, Filas.PEDIDOS_APROVADOS);

            new ConsumidorSqs(sqs, Filas.PEDIDOS_APROVADOS, urlAprovados,
                    SistemaLogisticaApp::registrarSaida).iniciar();

        } catch (SdkException e) {
            logger.error("Erro de comunicacao com o SQS: {}", e.getMessage(), e);
            System.exit(1);
        }
    }

    private static void registrarSaida(Message mensagem) {
        Pedido pedido = PedidoJson.fromJson(mensagem.body());
        logger.debug("Pedido aprovado recebido: {}", pedido);

        if (pedido.getStatus() != StatusPedido.APROVADO) {
            throw new IllegalStateException("pedido " + pedido.getId()
                    + " com status " + pedido.getStatus() + " nao pode ser despachado");
        }

        if (!despachados.add(pedido.getId())) {
            logger.warn("Pedido {} ja foi despachado anteriormente (mensagem duplicada). Ignorando.",
                    pedido.getId());
            return;
        }

        logger.info("SAIDA REGISTRADA >> pedido={} | codigo={} | produto={} | quantidade={} | valor unit.={} | total={}",
                pedido.getId(), pedido.getCodigo(), pedido.getProduto(),
                pedido.getQuantidade(), pedido.getValor(), pedido.getValorTotal());
    }
}
