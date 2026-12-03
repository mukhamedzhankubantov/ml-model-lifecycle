package com.mlops.modellifecycle.client;

import com.mlops.modellifecycle.domain.DownstreamRejected;
import com.mlops.modellifecycle.domain.DownstreamUnavailable;
import com.mlops.modellifecycle.domain.ModelId;
import com.mlops.modellifecycle.domain.ModelRegistryPort;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

@Component
public class HttpModelRegistryClient implements ModelRegistryPort {

    private final RestClient downstream;

    public HttpModelRegistryClient(RestClient downstreamRestClient) {
        this.downstream = downstreamRestClient;
    }

    @Override
    public void publish(ModelId id) {
        try {
            downstream.post()
                    .uri("/models/{id}/publish", id.getValue())
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientResponseException ex) {
            throw map(ex.getStatusCode().value());
        } catch (ResourceAccessException ex) {
            throw new DownstreamUnavailable("downstream timeout or unreachable");
        }
    }

    static RuntimeException map(int status) {
        if (status == 429 || status >= 500) {
            return new DownstreamUnavailable("downstream " + status);
        }
        return new DownstreamRejected("downstream " + status);
    }
}
