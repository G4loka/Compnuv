package br.edu.utfpr.pedidos.portalvendas;

import java.math.BigDecimal;
import java.util.Scanner;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import br.edu.utfpr.pedidos.commons.Filas;
import br.edu.utfpr.pedidos.commons.Pedido;
import br.edu.utfpr.pedidos.commons.PedidoJson;
import br.edu.utfpr.pedidos.commons.SqsClientFactory;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.MessageAttributeValue;
import software.amazon.awssdk.services.sqs.model.SendMessageRequest;
import software.amazon.awssdk.services.sqs.model.SendMessageResponse;

public class PortalVendasApp {

    private static final Logger logger = LoggerFactory.getLogger(PortalVendasApp.class);

    public static void main(String[] args) {
        logger.info("=== Portal de Vendas iniciado ===");

        try (SqsClient sqs = SqsClientFactory.criar();
             Scanner scanner = new Scanner(System.in)) {

            String urlFila = SqsClientFactory.obterUrlFila(sqs, Filas.PEDIDOS_NOVOS);

            while (true) {
                System.out.println();
                System.out.println("---- Novo pedido (digite 'sair' no codigo para encerrar) ----");

                String codigoTxt = ler(scanner, "Codigo: ");
                if (codigoTxt == null || codigoTxt.equalsIgnoreCase("sair")) {
                    break;
                }

                Pedido pedido;
                try {
                    int codigo = lerInteiro(codigoTxt, "codigo");
                    String produto = exigir(ler(scanner, "Produto: "), "produto");
                    int quantidade = lerInteiro(ler(scanner, "Quantidade: "), "quantidade");
                    BigDecimal valor = lerValor(ler(scanner, "Valor unitario: "));

                    if (quantidade <= 0) {
                        throw new IllegalArgumentException("quantidade deve ser maior que zero");
                    }
                    pedido = Pedido.novo(codigo, produto, quantidade, valor);
                } catch (IllegalArgumentException e) {
                    logger.warn("Dados invalidos: {}. Pedido descartado, tente novamente.", e.getMessage());
                    continue;
                }

                enviar(sqs, urlFila, pedido);
            }

        } catch (SdkException e) {
            logger.error("Erro de comunicacao com o SQS: {}", e.getMessage(), e);
            System.exit(1);
        }

        logger.info("=== Portal de Vendas encerrado ===");
    }

    private static void enviar(SqsClient sqs, String urlFila, Pedido pedido) {
        String json = PedidoJson.toJson(pedido);
        logger.debug("Payload gerado: {}", json);

        try {
            SendMessageResponse response = sqs.sendMessage(SendMessageRequest.builder()
                    .queueUrl(urlFila)
                    .messageBody(json)
                    .messageAttributes(java.util.Map.of("status", MessageAttributeValue.builder()
                            .dataType("String")
                            .stringValue(pedido.getStatus().name())
                            .build()))
                    .build());
            logger.info("Pedido {} (codigo {}) enviado para '{}' com status {}. MessageId={}",
                    pedido.getId(), pedido.getCodigo(), Filas.PEDIDOS_NOVOS, pedido.getStatus(), response.messageId());
        } catch (SdkException e) {
            logger.error("Falha ao enviar o pedido {} para a fila '{}': {}",
                    pedido.getId(), Filas.PEDIDOS_NOVOS, e.getMessage());
        }
    }

    private static String ler(Scanner scanner, String rotulo) {
        System.out.print(rotulo);
        System.out.flush();
        if (!scanner.hasNextLine()) {
            return null;
        }
        return scanner.nextLine().trim();
    }

    private static String exigir(String valor, String campo) {
        if (valor == null || valor.isBlank()) {
            throw new IllegalArgumentException(campo + " e obrigatorio");
        }
        return valor;
    }

    private static int lerInteiro(String valor, String campo) {
        try {
            return Integer.parseInt(exigir(valor, campo));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(campo + " deve ser um numero inteiro");
        }
    }

    private static BigDecimal lerValor(String valor) {
        String txt = exigir(valor, "valor");
        if (txt.contains(",")) {
            txt = txt.replace(".", "").replace(",", ".");
        }
        try {
            BigDecimal v = new BigDecimal(txt);
            if (v.signum() < 0) {
                throw new IllegalArgumentException("valor nao pode ser negativo");
            }
            return v;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("valor deve ser numerico (ex.: 1500,90)");
        }
    }
}
