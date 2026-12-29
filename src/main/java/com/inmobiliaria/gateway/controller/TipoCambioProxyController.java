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

        return webClientBuilder.build().get()
                .uri(url)
                .header(HttpHeaders.USER_AGENT, "Mozilla/5.0 (compatible; InmobiliariaTipoCambio/1.0)")
                .header(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE)
                .exchangeToMono(response -> response.bodyToMono(String.class)
                        .defaultIfEmpty("")
                        .map(body -> {
                            if (response.statusCode().is2xxSuccessful() && body.trim().startsWith("{")) {
                                return ResponseEntity.ok()
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .body(body);
                            }
                            return error(response.statusCode().value(), body);
                        }))
                .timeout(Duration.ofSeconds(20))
                .onErrorResume(e -> Mono.just(error(0, e.getClass().getSimpleName() + ": " + e.getMessage())));
    }

    private ResponseEntity<String> error(int status, String body) {
        String snippet = body == null ? "" : body.substring(0, Math.min(160, body.length()))
                .replace("\\", "\\\\")
                .replace("\"", "'")
                .replace("\n", " ")
                .replace("\r", " ");
        String json = "{\"error\":\"No se pudo obtener el tipo de cambio SBS\",\"upstreamStatus\":"
                + status + ",\"upstreamBody\":\"" + snippet + "\"}";
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                .contentType(MediaType.APPLICATION_JSON)
                .body(json);
    }
}
