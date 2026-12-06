package br.edu.utfpr.pedidos.commons;

import java.net.URI;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import software.amazon.awssdk.auth.credentials.ProfileCredentialsProvider;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.profiles.Profile;
import software.amazon.awssdk.profiles.ProfileFile;
import software.amazon.awssdk.profiles.ProfileFileSystemSetting;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.SqsClientBuilder;
import software.amazon.awssdk.services.sqs.model.CreateQueueRequest;
import software.amazon.awssdk.services.sqs.model.GetQueueUrlRequest;
import software.amazon.awssdk.services.sqs.model.QueueAttributeName;
import software.amazon.awssdk.services.sqs.model.QueueDoesNotExistException;

public final class SqsClientFactory {

    private static final Logger logger = LoggerFactory.getLogger(SqsClientFactory.class);
    private static final Region REGIAO_PADRAO = Region.US_EAST_1;

    private SqsClientFactory() {
    }

    public static SqsClient criar() {
        String nomePerfil = ProfileFileSystemSetting.AWS_PROFILE.getStringValue().orElse("default");
        Optional<Profile> perfil = carregarPerfil(nomePerfil);

        Region regiao = resolverRegiao(perfil);
        Optional<String> endpoint = resolverEndpoint(perfil);

        SqsClientBuilder builder = SqsClient.builder()
                .credentialsProvider(ProfileCredentialsProvider.builder().profileName(nomePerfil).build())
                .region(regiao)
                .httpClientBuilder(UrlConnectionHttpClient.builder());

        endpoint.ifPresent(url -> builder.endpointOverride(URI.create(url)));

        logger.info("Cliente SQS configurado: perfil={}, regiao={}, endpoint={}",
                nomePerfil, regiao, endpoint.orElse("padrao AWS"));
        return builder.build();
    }

    public static String obterUrlFila(SqsClient sqs, String nomeFila) {
        try {
            String url = sqs.getQueueUrl(GetQueueUrlRequest.builder().queueName(nomeFila).build()).queueUrl();
            logger.debug("Fila '{}' encontrada: {}", nomeFila, url);
            return url;
        } catch (QueueDoesNotExistException e) {
            logger.warn("Fila '{}' nao existe. Criando a fila...", nomeFila);
            String url = sqs.createQueue(CreateQueueRequest.builder()
                    .queueName(nomeFila)
                    .attributes(java.util.Map.of(
                            QueueAttributeName.RECEIVE_MESSAGE_WAIT_TIME_SECONDS, "20",
                            QueueAttributeName.VISIBILITY_TIMEOUT, "30"))
                    .build()).queueUrl();
            logger.info("Fila '{}' criada: {}", nomeFila, url);
            return url;
        }
    }

    private static Optional<Profile> carregarPerfil(String nomePerfil) {
        try {
            Optional<Profile> perfil = ProfileFile.defaultProfileFile().profile(nomePerfil);
            if (perfil.isEmpty()) {
                logger.warn("Perfil '{}' nao encontrado nos arquivos do aws-cli (~/.aws)", nomePerfil);
            }
            return perfil;
        } catch (SdkException | IllegalStateException e) {
            logger.warn("Nao foi possivel ler os arquivos do aws-cli: {}", e.getMessage());
            return Optional.empty();
        }
    }

    private static Region resolverRegiao(Optional<Profile> perfil) {
        String regiao = firstNonBlank(
                System.getProperty("aws.region"),
                System.getenv("AWS_REGION"),
                System.getenv("AWS_DEFAULT_REGION"),
                perfil.flatMap(p -> p.property("region")).orElse(null));
        if (regiao == null) {
            logger.debug("Regiao nao configurada; usando {}", REGIAO_PADRAO);
            return REGIAO_PADRAO;
        }
        return Region.of(regiao);
    }

    private static Optional<String> resolverEndpoint(Optional<Profile> perfil) {
        return Optional.ofNullable(firstNonBlank(
                System.getProperty("sqs.endpoint"),
                System.getenv("AWS_ENDPOINT_URL_SQS"),
                System.getenv("AWS_ENDPOINT_URL"),
                perfil.flatMap(p -> p.property("endpoint_url")).orElse(null)));
    }

    private static String firstNonBlank(String... valores) {
        for (String v : valores) {
            if (v != null && !v.isBlank()) {
                return v.trim();
            }
        }
        return null;
    }
}
