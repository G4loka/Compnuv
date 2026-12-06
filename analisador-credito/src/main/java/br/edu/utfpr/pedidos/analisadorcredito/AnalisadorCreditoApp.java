package br.edu.utfpr.pedidos.analisadorcredito;

import java.util.Map;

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
import software.amazon.awssdk.services.sqs.model.MessageAttributeValue;
import software.amazon.awssdk.services.sqs.model.SendMessageRequest;
import software.amazon.awssdk.services.sqs.model.SendMessageResponse;

public class AnalisadorCreditoApp {

    private static final Logger logger = LoggerFactory.getLogger(AnalisadorCreditoApp.class);

    public static void main(String[] args) {
        logger.info("=== Analisador de Credito iniciado ===");

        try (SqsClient sqs = SqsClientFactory.criar()) {
            String urlNovos = SqsClientFactory.obterUrlFila(sqs, Filas.PEDIDOS_NOVOS);
            String urlAprovados = SqsClientFactory.obterUrlFila(sqs, Filas.PEDIDOS_APROVADOS);

            new ConsumidorSqs(sqs, Filas.PEDIDOS_NOVOS, urlNovos,
                    mensagem -> analisar(sqs, urlAprovados, mensagem)).iniciar();

        } catch (SdkException e) {
            logger.error("Erro de comunicacao com o SQS: {}", e.getMessage(), e);
            System.exit(1);
        }
    }

    private static void analisar(SqsClient sqs, String urlAprovados, Message mensagem) {
        Pedido pedido = PedidoJson.fromJson(mensagem.body());
        logger.info("Pedido recebido para analise: {}", pedido);

        if (pedido.getStatus() != StatusPedido.CRIADO) {
            logger.warn("Pedido {} chegou com status {} (esperado CRIADO). Sera reencaminhado como APROVADO.",
                    pedido.getId(), pedido.getStatus());
        }

        logger.debug("Validando pagamento do pedido {} (valor total {})", pedido.getId(), pedido.getValorTotal());
        pedido.alterarStatus(StatusPedido.APROVADO);

        String json = PedidoJson.toJson(pedido);
        SendMessageResponse response = sqs.sendMessage(SendMessageRequest.builder()
                .queueUrl(urlAprovados)
                .messageBody(json)
                .messageAttributes(Map.of("status", MessageAttributeValue.builder()
                        .dataType("String")
                        .stringValue(pedido.getStatus().name())
                        .build()))
                .build());

        logger.info("Pedido {} APROVADO e enviado para '{}'. MessageId={}",
                pedido.getId(), Filas.PEDIDOS_APROVADOS, response.messageId());
    }
}
