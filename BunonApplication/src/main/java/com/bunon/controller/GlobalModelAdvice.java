package com.bunon.controller;

import com.bunon.model.Cart;
import com.bunon.model.Fmt;
import com.bunon.model.Role;
import com.bunon.model.User;
import com.bunon.repository.CartRepository;
import com.bunon.repository.UserRepository;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

/**
 * Adds common model attributes to every view: the logged-in user, cart badge count,
 * delivery location for the topbar, and a currency formatter for domestic/international customers.
 */
@ControllerAdvice
public class GlobalModelAdvice {

    public static final class MoneyFormatter {
        public String money(double bdt, String currency) { return Fmt.money(bdt, currency); }
        public String shortMoney(double bdt, String currency) { return Fmt.moneyShort(bdt, currency); }
    }

    private static final MoneyFormatter FORMATTER = new MoneyFormatter();

    private final UserRepository userRepository;
    private final CartRepository cartRepository;

    public GlobalModelAdvice(UserRepository userRepository, CartRepository cartRepository) {
        this.userRepository = userRepository;
        this.cartRepository = cartRepository;
    }

    @ModelAttribute("me")
    public User currentUser(Authentication auth) {
        if (auth == null || auth instanceof AnonymousAuthenticationToken) {
            return null;
        }
        return userRepository.findByEmail(auth.getName()).orElse(null);
    }

    @ModelAttribute("cartCount")
    public int cartCount(Authentication auth) {
        User me = currentUser(auth);
        if (me == null || me.getRole() != Role.CUSTOMER) {
            return 0;
        }
        return cartRepository.findByCustomerId(me.getId()).map(Cart::getItemCount).orElse(0);
    }

    @ModelAttribute("activeCurrency")
    public String activeCurrency(Authentication auth) {
        User me = currentUser(auth);
        if (me != null && me.getRole() == Role.CUSTOMER) {
            return me.getEffectiveCurrency();
        }
        return "BDT";
    }

    @ModelAttribute("deliveryLocation")
    public String deliveryLocation(Authentication auth) {
        User me = currentUser(auth);
        if (me != null && me.getRole() == Role.CUSTOMER) {
            return me.getEffectiveCountry() + " (" + me.getEffectiveCurrency() + ")";
        }
        return "Bangladesh & Worldwide";
    }

    @ModelAttribute("fmt")
    public MoneyFormatter moneyFormatter() {
        return FORMATTER;
    }
}
