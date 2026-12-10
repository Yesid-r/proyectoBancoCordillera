package co.bancocordillera.transferencias.infraestructura.config;

import co.bancocordillera.transferencias.dominio.reglas.ReglasTransferencia;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
class RelojConfig {
    @Bean
    Clock reloj() {
        return Clock.system(ReglasTransferencia.ZONA_BANCO);
    }
}
