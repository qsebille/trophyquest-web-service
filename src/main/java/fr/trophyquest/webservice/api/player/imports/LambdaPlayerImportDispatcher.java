package fr.trophyquest.webservice.api.player.imports;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.core.SdkBytes;
import software.amazon.awssdk.services.lambda.LambdaClient;
import software.amazon.awssdk.services.lambda.model.InvocationType;
import software.amazon.awssdk.services.lambda.model.InvokeRequest;

import java.io.IOException;
import java.util.UUID;

@Component
@Profile("prod & !local")
class LambdaPlayerImportDispatcher implements PlayerImportDispatcher {

    private final LambdaClient lambda;
    private final ObjectMapper json;
    private final String functionName;

    LambdaPlayerImportDispatcher(LambdaClient lambda, ObjectMapper json,
                                 @Value("${app.player-import.function-name}") String functionName) {
        this.lambda = lambda;
        this.json = json;
        this.functionName = functionName;
    }

    @Override
    public void dispatch(UUID requestId, String onlineId) throws IOException {
        var payload = json.writeValueAsBytes(new FetcherEvent(requestId, onlineId));
        var result = lambda.invoke(InvokeRequest.builder()
                .functionName(functionName)
                .invocationType(InvocationType.EVENT)
                .payload(SdkBytes.fromByteArray(payload))
                .build());
        if (!Integer.valueOf(202).equals(result.statusCode())) {
            throw new IOException("The PSN fetcher did not accept the import.");
        }
    }

    private record FetcherEvent(UUID requestId, String profileName) {
    }
}
