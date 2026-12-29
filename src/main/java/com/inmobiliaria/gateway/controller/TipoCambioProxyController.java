package com.inmobiliaria.gateway.controller;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.net.URI;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

@RestController
@RequestMapping("/api/public/tipo-cambio-sbs")
public class TipoCambioProxyController {

    private static final String BCRP_API =
            "https://estadisticas.bcrp.gob.pe/estadisticas/series/api/PD04639PD-PD04640PD/json/%s/%s";
    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final String ERROR_BODY =
            "{\"error\":\"No se pudo obtener el tipo de cambio SBS\"}";

    private final WebClient.Builder webClientBuilder;

    public TipoCambioProxyController(WebClient.Builder webClientBuilder) {
        this.webClientBuilder = webClientBuilder;
    }

    @GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
    public Mono<ResponseEntity<String>> obtenerTipoCambioSbs() {
        LocalDate hoy = LocalDate.now(ZoneId.of("America/Lima"));
        String url = String.format(BCRP_API, hoy.minusDays(7).format(FMT), hoy.format(FMT));

        return fetchDirecto(url)
                .switchIfEmpty(Mono.defer(() -> fetchViaJina(url)))
                .map(json -> ResponseEntity.ok()
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(json))
                .defaultIfEmpty(ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(ERROR_BODY))
                .onErrorResume(e -> Mono.just(ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(ERROR_BODY)));
    }

    private Mono<String> fetchDirecto(String url) {
        return webClientBuilder.build().get()
                .uri(url)
                .header(HttpHeaders.USER_AGENT, "Mozilla/5.0 (compatible; InmobiliariaTipoCambio/1.0)")
                .header(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE)
                .exchangeToMono(response -> response.bodyToMono(String.class)
                        .defaultIfEmpty("")
                        .flatMap(body -> esJsonBcrpValido(body) ? Mono.just(body) : Mono.empty()))
                .timeout(Duration.ofSeconds(15))
                .onErrorResume(e -> Mono.empty());
    }

    private Mono<String> fetchViaJina(String url) {
        URI jinaUri = URI.create("https://r.jina.ai/" + url);
        return webClientBuilder.build().get()
                .uri(jinaUri)
                .header(HttpHeaders.ACCEPT, "text/plain")
                .exchangeToMono(response -> response.bodyToMono(String.class)
                        .defaultIfEmpty("")
                        .flatMap(body -> {
                            String json = extraerJson(body);
                            return json != null && esJsonBcrpValido(json) ? Mono.just(json) : Mono.empty();
                        }))
                .timeout(Duration.ofSeconds(30))
                .onErrorResume(e -> Mono.empty());
    }

    private String extraerJson(String body) {
        if (body == null) return null;
        int inicio = body.indexOf('{');
        int fin = body.lastIndexOf('}');
        if (inicio < 0 || fin <= inicio) return null;
        return body.substring(inicio, fin + 1);
    }

    private boolean esJsonBcrpValido(String body) {
        return body != null
                && body.trim().startsWith("{")
                && body.contains("\"periods\"");
    }
}
