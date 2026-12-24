package de.oberamsystems.slm.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class FinanceManagementController {

    @GetMapping("/finance-management")
    public String index() {
        return "finance-management";
    }

    @GetMapping("/spend-management")
    public String legacySpendRedirect() {
        return "redirect:/finance-management";
    }
}
