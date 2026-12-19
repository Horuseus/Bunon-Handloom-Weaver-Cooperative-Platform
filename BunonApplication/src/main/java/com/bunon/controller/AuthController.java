package com.bunon.controller;

import com.bunon.model.CountryCatalog;
import com.bunon.model.Role;
import com.bunon.model.User;
import com.bunon.model.Weaver;
import com.bunon.repository.WeaverRepository;
import com.bunon.service.UserService;
import com.bunon.service.VerificationService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** Login and sign-up pages for weavers, cooperative members, and domestic/international customers. */
@Controller
public class AuthController {

    private final UserService userService;
    private final VerificationService verificationService;
    private final WeaverRepository weaverRepository;

    public AuthController(UserService userService, VerificationService verificationService,
                          WeaverRepository weaverRepository) {
        this.userService = userService;
        this.verificationService = verificationService;
        this.weaverRepository = weaverRepository;
    }

    @GetMapping("/login")
    public String loginPage() {
        return "login";
    }

    @GetMapping("/signup")
    public String signupPage(@RequestParam(defaultValue = "WEAVER") String role, Model model) {
        model.addAttribute("role", role);
        model.addAttribute("country", CountryCatalog.DOMESTIC);
        model.addAttribute("preferredCurrency", "BDT");
        addCatalogs(model);
        return "signup";
    }

    @PostMapping("/signup")
    public String signup(@RequestParam String role, @RequestParam String name, @RequestParam String username,
                         @RequestParam String email,
                         @RequestParam(required = false) String phone,
                         @RequestParam String password, @RequestParam String confirmPassword,
                         @RequestParam(required = false) String district,
                         @RequestParam(required = false) String specialization,
                         @RequestParam(required = false) String deliveryAddress,
                         @RequestParam(required = false, defaultValue = "Bangladesh") String country,
                         @RequestParam(required = false) String city,
                         @RequestParam(required = false) String postalCode,
                         @RequestParam(required = false) String preferredCurrency,
                         @RequestParam(required = false) String nidNumber,
                         @RequestParam(required = false) MultipartFile nidImage,
                         Model model, RedirectAttributes ra) {
        try {
            if (!password.equals(confirmPassword)) {
                throw new IllegalArgumentException("The two passwords do not match.");
            }
            Role chosen = Role.valueOf(role);
            boolean isWeaverType = chosen == Role.WEAVER || chosen == Role.COOPERATIVE_MEMBER;
            if (isWeaverType) {
                verificationService.validateSubmission(nidNumber, nidImage);
            }

            User user = userService.register(chosen, name, username, email, phone, password, district,
                    specialization, deliveryAddress, country, city, postalCode, preferredCurrency);

            if (isWeaverType) {
                Weaver weaver = weaverRepository.findByUserEmail(user.getEmail()).orElseThrow();
                verificationService.submit(weaver, nidNumber, nidImage);
            }
            ra.addFlashAttribute("message", isWeaverType
                    ? "Account created. An administrator will check your NID. Please log in."
                    : "Account created. Please log in.");
            return "redirect:/login";
        } catch (IllegalArgumentException e) {
            model.addAttribute("error", e.getMessage());
            model.addAttribute("role", role);
            model.addAttribute("name", name);
            model.addAttribute("username", username);
            model.addAttribute("email", email);
            model.addAttribute("phone", phone);
            model.addAttribute("district", district);
            model.addAttribute("specialization", specialization);
            model.addAttribute("deliveryAddress", deliveryAddress);
            model.addAttribute("country", country);
            model.addAttribute("city", city);
            model.addAttribute("postalCode", postalCode);
            model.addAttribute("preferredCurrency", preferredCurrency);
            model.addAttribute("nidNumber", nidNumber);
            addCatalogs(model);
            return "signup";
        }
    }

    private void addCatalogs(Model model) {
        model.addAttribute("countries", CountryCatalog.countryNames());
        model.addAttribute("currencies", CountryCatalog.currencyCodes());
    }
}
