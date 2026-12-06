package br.edu.utfpr.pedidos.commons;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.DeleteMessageRequest;
import software.amazon.awssdk.services.sqs.model.Message;
import software.amazon.awssdk.services.sqs.model.MessageSystemAttributeName;
import software.amazon.awssdk.services.sqs.model.ReceiveMessageRequest;

public final class ConsumidorSqs {

    @FunctionalInterface
    public interface Processador {
        void processar(Message mensagem) throws Exception;
    }

    public static final int LONG_POLLING_SEGUNDOS = 20;
    private static final int MAX_MENSAGENS = 10;
    private static final int VISIBILITY_TIMEOUT_SEGUNDOS = 30;
    private static final long ESPERA_APOS_ERRO_MS = 5_000;

    private static final Logger logger = LoggerFactory.getLogger(ConsumidorSqs.class);

    private final SqsClient sqs;
    private final String nomeFila;
    private final String urlFila;
    private final Processador processador;

    private volatile boolean executando = true;
    private final CountDownLatch finalizado = new CountDownLatch(1);

    public ConsumidorSqs(SqsClient sqs, String nomeFila, String urlFila, Processador processador) {
        this.sqs = sqs;
        this.nomeFila = nomeFila;
        this.urlFila = urlFila;
        this.processador = processador;
    }

    public void iniciar() {
        registrarShutdownHook();
        logger.info("Monitorando a fila '{}' com Long Polling de {}s (Ctrl+C para encerrar)",
                nomeFila, LONG_POLLING_SEGUNDOS);
        try {
            while (executando) {
                consumirLote();
            }
        } finally {
            logger.info("Consumidor da fila '{}' encerrado", nomeFila);
            finalizado.countDown();
        }
    }

    public void parar() {
        executando = false;
    }

    private void consumirLote() {
        List<Message> mensagens;
        try {
            ReceiveMessageRequest request = ReceiveMessageRequest.builder()
                    .queueUrl(urlFila)
                    .maxNumberOfMessages(MAX_MENSAGENS)
                    .visibilityTimeout(VISIBILITY_TIMEOUT_SEGUNDOS)
                    .waitTimeSeconds(LONG_POLLING_SEGUNDOS)
                    .messageSystemAttributeNames(MessageSystemAttributeName.APPROXIMATE_RECEIVE_COUNT)
                    .build();
            logger.debug("Aguardando mensagens na fila '{}'...", nomeFila);
            mensagens = sqs.receiveMessage(request).messages();
        } catch (SdkException e) {
            if (!executando) {
                return;
            }
            logger.error("Erro ao receber mensagens da fila '{}': {}. Nova tentativa em {}s",
                    nomeFila, e.getMessage(), ESPERA_APOS_ERRO_MS / 1000);
            dormir(ESPERA_APOS_ERRO_MS);
            return;
        }

        if (mensagens.isEmpty()) {
            logger.debug("Nenhuma mensagem recebida em {}s na fila '{}'", LONG_POLLING_SEGUNDOS, nomeFila);
            return;
        }

        logger.debug("{} mensagem(ns) recebida(s) da fila '{}'", mensagens.size(), nomeFila);
        for (Message mensagem : mensagens) {
            tratar(mensagem);
        }
    }

    private void tratar(Message mensagem) {
        String recebimentos = mensagem.attributes().getOrDefault(
                MessageSystemAttributeName.APPROXIMATE_RECEIVE_COUNT, "1");
        logger.debug("Mensagem {} (recebida {} vez(es)): {}", mensagem.messageId(), recebimentos, mensagem.body());
        if (!"1".equals(recebimentos)) {
            logger.warn("Mensagem {} esta sendo reprocessada (tentativa {})", mensagem.messageId(), recebimentos);
        }

        try {
            processador.processar(mensagem);
        } catch (PayloadInvalidoException e) {
            logger.error("Mensagem {} com payload invalido ({}). Ela NAO sera apagada; "
                    + "configure uma DLQ para isola-la.", mensagem.messageId(), e.getMessage());
            return;
        } catch (Exception e) {
            logger.error("Falha ao processar a mensagem {}: {}. Ela NAO sera apagada e "
                    + "voltara para a fila apos o visibility timeout.", mensagem.messageId(), e.getMessage(), e);
            return;
        }

        apagar(mensagem);
    }

    private void apagar(Message mensagem) {
        try {
            sqs.deleteMessage(DeleteMessageRequest.builder()
                    .queueUrl(urlFila)
                    .receiptHandle(mensagem.receiptHandle())
                    .build());
            logger.debug("Mensagem {} apagada da fila '{}'", mensagem.messageId(), nomeFila);
        } catch (SdkException e) {
            logger.error("Nao foi possivel apagar a mensagem {} da fila '{}': {}",
                    mensagem.messageId(), nomeFila, e.getMessage());
        }
    }

    private void registrarShutdownHook() {
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            logger.info("Sinal de encerramento recebido. Finalizando apos o ciclo atual...");
            parar();
            try {
                if (!finalizado.await(LONG_POLLING_SEGUNDOS + 5, TimeUnit.SECONDS)) {
                    logger.warn("Tempo de encerramento excedido");
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }, "shutdown-" + nomeFila));
    }

    private static void dormir(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
