# Kwotowanie pary X/Y musi być denominowane w Y — i nic tego nie sprawdza

**Status:** open · **Priorytet:** P2 · **Rodzina:** `market` (`vidulum-quotation`, `vidulum-quotation-api`)
**Znalezione:** 2026-12-29, przy K15 (`Money` odmawia arytmetyki na różnych walutach)

## Problem, zmierzony

`BrokerQuotationProvider.onPriceChange` przyjmuje opublikowaną cenę **wraz z jej etykietą waluty, na
wiarę**:

```java
public final void onPriceChange(PriceChangedEvent event) {
    AssetPriceMetadata priceMetadata = AssetPriceMetadata.builder()
            .symbol(event.getSymbol())
            .currentPrice(event.getCurrentPrice())   // ← nikt nie pyta, czy to waluta symbolu
            ...
    cache.put(event.getSymbol(), priceMetadata);
}
```

Nic w tej ścieżce nie sprawdza, że cena pary `X/Y` jest wyrażona w `Y`. `AssetPriceMetadata` nie ma
**żadnej** walidacji.

**Tuż obok, w tym samym artefakcie, ta sama reguła jest egzekwowana.** `FxRate.convert` odmawia
przeliczenia ceny w niewłaściwej walucie:

```java
if (!price.getCurrency().equals(base.getId())) {
    throw new IllegalArgumentException(
            "A rate of %s/%s cannot convert a price in %s".formatted(base.getId(), quote.getId(), price.getCurrency()));
}
```

Czyli reguła jest w projekcie znana i zapisana — po prostu nie na wejściu.

## Jak to wyszło

Przy K15 `Money.plus`/`minus` zaczęły odmawiać arytmetyki na dwóch walutach. Padł
`TradingPortfolioIntegrationTest.shouldBuyBitcoinTest`:

```
cannot subtract 57000.0000 EUR and 57000.000 USD
  → PortfolioSummaryMapper:591   (profit = coveredValue.minus(knownCost))
  → getPortfolio(id, "EUR")
```

Przyczyną okazał się jeden argument w fixture:

```java
changePrice("BINANCE", "USD", "EUR", 0.95, "USD", 0);   // para USD/EUR, cena oznaczona USD
```

Portfel trzymał **60 000 USD gotówki**; przy wycenie w euro gotówka jest zwykłym aktywem o tickerze
`USD`, więc pytanie brzmi `USD/EUR` i dostaje z cache cenę `0.95 USD`. Stąd `60000 × 0,95 = 57000`
**USD** po stronie wartości, przy `57000 EUR` po stronie kosztu.

**Fixture naprawiony, luka nie.** Test opublikował bzdurę i system ją przyjął — poprawka jednego
argumentu usuwa objaw w jednym miejscu.

## Dlaczego to przetrwało tak długo

Najciekawsza część, i powód, dla którego warto to zapisać osobno: **ta sama zła dana miała dwa różne
losy w jednym przepływie.**

```java
knownCost    = denominateInCurrency(...)  →  Money.of(updatedAmount, currency.getId())  // WYMUSZA etykietę
coveredValue = quote.getCurrentPrice().multiply(qty)                                     // DZIEDZICZY etykietę
```

`denominateInCurrency` nadpisuje walutę wartością docelową niezależnie od tego, co mówi kwotowanie —
więc po tej stronie zła dana wyglądała poprawnie. Druga ścieżka dziedziczy etykietę ceny i dlatego
kłamstwo wyszło. **Wymuszanie etykiety maskuje złe dane** i gwarantuje, że jedna z dwóch stron zawsze
wygląda dobrze.

## Zakres ryzyka dzisiaj

| | |
|---|---|
| producenci cen w produkcji | **jeden**: `QuoteRestController.changePrice`, gdzie `currency` jest wolnym parametrem żądania |
| adapter OKX | nie publikuje jeszcze cen — gdy zacznie, będzie drugim wejściem |
| konsumenci | `PortfolioSummaryMapper` (wycena w walucie), `QuotationService.chainThroughPivot`, `RiskManagementEngine` |

Ryzyko jest więc dziś **ograniczone i tanie do zamknięcia** — jedno wejście. Po podłączeniu OKX albo
dowolnego innego dostawcy przestanie takie być.

## Proponowane rozwiązanie

**Walidacja na wejściu, nie u konsumentów.** `onPriceChange` (albo sam `PriceChangedEvent`) odmawia,
gdy `currentPrice.getCurrency()` nie jest walutą `symbol.getDestination()`.

- `IllegalArgumentException`, tym samym rozumowaniem co w K15: publikacja kwotowania w niewłaściwej
  walucie to defekt producenta, nie porażka biznesowa właściciela
- komunikat nazywa **parę i walutę ceny** — bo tylko to rozróżnia pomyłkę od zamierzonej konwencji
- **uwaga na parę `X/X`:** `find` zwraca dla niej `Price.one(destination)`, więc reguła jest spełniona
  z definicji; nie wolno jej jednak sprawdzać **po** stronie cache, bo ta ścieżka cache omija
- **do rozstrzygnięcia osobno:** czy `denominateInCurrency` ma dalej **wymuszać** walutę docelową, czy
  **walidować** jak `FxRate.convert`. Wymuszanie jest dziś jedynym powodem, dla którego ta sama zła
  dana nie wywaliła obu stron naraz

## Definicja ukończenia

- kwotowanie pary `X/Y` z ceną w walucie innej niż `Y` → odmowa na wejściu, z parą i walutą w komunikacie
- `X/X` nadal przechodzi (arytmetyka, nie dane rynkowe)
- test negatywny: opublikowanie `USD/EUR` z ceną `0.95 USD` jest odrzucone
- przegląd pozostałych publikacji w testach: czy któraś jeszcze polega na dzisiejszym braku kontroli
- pełny reaktor zielony — zmiana dotyka `vidulum-quotation-api`, czyli kontraktu

## Powiązane

- **K15** — `Money` odmawia arytmetyki na różnych walutach; to znalezisko wyszło z jego przebiegu
- **M7** — ta sama reguła o warstwę wyżej, po stronie ingestion: wiersz wyciągu w obcej walucie
- `wealth/vidulum-portfolio/.../PortfolioSummaryMapper.java` — konsument, u którego objaw się pokazał
