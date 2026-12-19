package com.bunon.model;

import jakarta.persistence.*;

/**
 * Everyone who can log in. The "role" says what kind of user they are.
 * Weavers and cooperative members also get a Weaver profile (see Weaver.java).
 * Note: the table is called app_user because "user" is a reserved word in SQL.
 */
@Entity
@Table(name = "app_user")
public class User {

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String name;

    @Column(unique = true)
    private String email;

    private String phone;
    private String passwordHash;

    @Enumerated(EnumType.STRING)
    private Role role;

    private String deliveryAddress;
    private String country = CountryCatalog.DOMESTIC;
    private String city;
    private String postalCode;
    private String preferredCurrency = "BDT";

    @Column(unique = true)
    private String username;

    private String profileImage;

    public User() { }

    public User(String name, String email, String phone, String passwordHash, Role role) {
        this.name = name; this.email = email; this.phone = phone; this.passwordHash = passwordHash; this.role = role;
    }

    public boolean isInternational() {
        return CountryCatalog.isInternational(country);
    }

    public String getEffectiveCountry() {
        return (country == null || country.isBlank()) ? CountryCatalog.DOMESTIC : country;
    }

    public String getEffectiveCurrency() {
        return (preferredCurrency == null || preferredCurrency.isBlank()) ? "BDT" : preferredCurrency;
    }

    public String getFullDeliveryAddress() {
        StringBuilder sb = new StringBuilder();
        if (deliveryAddress != null && !deliveryAddress.isBlank()) sb.append(deliveryAddress.trim());
        if (city != null && !city.isBlank()) {
            if (!sb.isEmpty()) sb.append(", ");
            sb.append(city.trim());
        }
        if (postalCode != null && !postalCode.isBlank()) {
            if (!sb.isEmpty()) sb.append(" ");
            sb.append(postalCode.trim());
        }
        if (country != null && !country.isBlank()) {
            if (!sb.isEmpty()) sb.append(", ");
            sb.append(country.trim());
        }
        return sb.toString();
    }

    public Long getId() { return id; }
    public String getName() { return name; }
    public String getEmail() { return email; }
    public String getPhone() { return phone; }
    public String getPasswordHash() { return passwordHash; }
    public Role getRole() { return role; }
    public String getDeliveryAddress() { return deliveryAddress; }       public void setDeliveryAddress(String v) { this.deliveryAddress = v; }
    public String getCountry() { return country; }                       public void setCountry(String v) { this.country = v; }
    public String getCity() { return city; }                             public void setCity(String v) { this.city = v; }
    public String getPostalCode() { return postalCode; }                 public void setPostalCode(String v) { this.postalCode = v; }
    public String getPreferredCurrency() { return preferredCurrency; }   public void setPreferredCurrency(String v) { this.preferredCurrency = v; }
    public String getUsername() { return username; }                     public void setUsername(String v) { this.username = v; }
    public String getProfileImage() { return profileImage; }             public void setProfileImage(String v) { this.profileImage = v; }
    public void setName(String v) { this.name = v; }
    public void setPhone(String v) { this.phone = v; }
    public void setPasswordHash(String v) { this.passwordHash = v; }
}
