package com.jaasielsilva.parkingpro.dashboard;

import com.jaasielsilva.parkingpro.shared.BusinessException;
import com.jaasielsilva.parkingpro.shared.Fuso;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.DateTimeException;
import java.time.YearMonth;

@RestController
@RequestMapping("/api/v1/dashboard")
public class DashboardController {

    private final DashboardService service;

    public DashboardController(DashboardService service) {
        this.service = service;
    }

    /** Painel do mes (yyyy-MM; padrao: mes atual). */
    @GetMapping
    public DashboardService.Dashboard painel(@RequestParam(required = false) String mes) {
        YearMonth m;
        try {
            m = mes == null || mes.isBlank() ? YearMonth.from(Fuso.hoje()) : YearMonth.parse(mes);
        } catch (DateTimeException e) {
            throw BusinessException.badRequest("Mes invalido (use yyyy-MM)");
        }
        return service.montar(m);
    }
}
