# Bunon (বুনন)

A web platform that lets handloom weavers and cooperatives in Bangladesh sell directly to domestic and international customers, cutting out middlemen for fairer profits. Customers can verify product authenticity through QR passports.

## Features

- Weaver onboarding, admin verification, and craft seals
- Product listings, design registry (look-alike detection), and QR passports
- Domestic and international customer shopping with indicative currency display, consolidated Dhaka export-hub checkout, and international courier routing (DHL, FedEx, EMS)
- Custom orders with quotes from matched weavers and staged escrow payments
- Cooperative group buying, raw material price tracker, micro-loans, and revenue sharing ledger
- Courier tracking, delay alerts, income impact analytics, and dispute management

## Tech Stack

Spring Boot (Java 17+), Spring MVC, Spring Data JPA, Spring Security, Thymeleaf, CSS, MySQL 8, Maven, Python FastAPI (AI service)

## Demo Accounts (Password: `bunon123`)

- Admin: `admin@bunon.test`
- Weaver: `weaver@bunon.test`
- Cooperative Member: `coop@bunon.test`
- Domestic Customer (Bangladesh / BDT): `customer@bunon.test`
- International Customer (United Kingdom / GBP): `intl@bunon.test`

## Run

```bash
git clone https://github.com/USER/REPO.git
cd REPO/BunonApplication
mvn spring-boot:run
```

For IntelliJ IDEA, open `BunonApplication/pom.xml` as a Maven project and run `BunonApplication`. Then open http://localhost:8080/

Requires Java 17+, MySQL 8, and Python 3.10+ (for the FastAPI service).

### Similarity service (optional)

```bash
cd ai-service
python -m venv .venv
.venv\Scripts\activate
pip install -r requirements.txt
uvicorn main:app --port 8000
```

To switch to `resnet18-mv1` for higher accuracy:

```bash
pip install torch torchvision
uvicorn main:app --port 8000
```

**Admin-only health checks:** `http://localhost:8080/health` and `http://localhost:8000/health` require a Bunon Administrator login (`admin@bunon.test` / `bunon123`).

## Team (CSE470, Section 02)

- MD. Fahim Abdullah Kayfe Khan (24101232)
- MD. Solaiman Sache (24101031)
- Tahmeed Labib Khan Majlis (24101513)
- Md. Monkasir Noor Siam (24101238)
