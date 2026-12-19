package com.pswied.zossen.securityoperations;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

import static com.pswied.zossen.securityoperations.SecuritySimulationCatalog.Scenario;

@RestController
@RequestMapping("/security-operations/admin/simulations")
public class SecuritySimulationController {

    private final SecuritySimulationService simulationService;

    public SecuritySimulationController(SecuritySimulationService simulationService) {
        this.simulationService = simulationService;
    }

    @GetMapping
    public List<Scenario> listScenarios() {
        return SecuritySimulationCatalog.list();
    }

    @PostMapping("/{scenarioId}/run")
    public SecuritySimulationService.SimulationResult runScenario(@PathVariable String scenarioId) {
        if (SecuritySimulationCatalog.list().stream().noneMatch(scenario -> scenario.id().equals(scenarioId))) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Security simulation not found");
        }
        return simulationService.run(scenarioId);
    }
}
