package co.bancocordillera.transferencias.infraestructura.config;

import co.bancocordillera.transferencias.dominio.ReglasTransferencia;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

@Configuration
class RelojConfig {

    /** Reloj inyectable: el día del límite diario se calcula en hora de Bogotá y las pruebas pueden fijarlo. */
    @Bean
    Clock reloj() {
        return Clock.system(ReglasTransferencia.ZONA_BANCO);
    }
}
