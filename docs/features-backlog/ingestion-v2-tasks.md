# Ingestion v2 — tablica zadań

**Ten plik jest źródłem prawdy o statusach.** Uzasadnienia, pomiary i diagramy są w
[projekcie](2026-10-24-data-ingestion-conductor-saga.md), specyfikacje modułów w
[katalogu projektowym](ingestion-conductor-design/00-index.md), a granice między artefaktami w
[audycie](ingestion-conductor-design/10-granice-artefaktow.md).

Zmieniając status, zmieniaj go **tutaj**, nie w projekcie — a potem przelicz tablicę:

```bash
python3 tools/task-board/refresh.py docs/features-backlog/ingestion-v2-tasks.md
```

Sekcje **Postęp**, **Gotowe do wzięcia** i **Graf zależności** są **wyprowadzane** z tabel w
„Zadania według ścieżek" i nie należy ich edytować ręcznie. Skrypt sprawdza przy okazji spójność:
nieznane id, duplikaty i wpisy w kolumnie „odblokowuje", którym po drugiej stronie nie odpowiada
zależność. Tryb `--check` nadaje się do CI.

**Ścieżka jest obowiązkowa.** Bez niej skrypt bierze tablicę OKX i melduje „up to date (142 tasks)" —
co czyta się jak sukces, a jedynym sygnałem jest liczba zadań niezgodna z tą tablicą (102).

**Dla świeżej sesji:** zacznij od „Gotowe do wzięcia" — to zadania otwarte, których wszystkie
zależności są zrobione. Opis każdego zadania, wraz z gotowym tytułem PR i definicją ukończenia,
jest w „Opisy zadań" niżej. Co zostało zrobione i czego się przy tym nauczyliśmy — w „Dziennik".

**Przestrzeń identyfikatorów tej tablicy jest własna** (litery K, S, M, Z, L, R, W, T, X).
Tablica OKX ma swoją (A–H), więc `F57` zawsze znaczy zadanie tamtej, a `S7` tej.

## Legenda

| priorytet | znaczenie |
|---|---|
| **P0** | blokuje pierwszy import end-to-end (fazy P0–P1 projektu) |
| **P1** | redukcja interakcji z userem: klasyfikacja, drabina, decyzje (faza P2) |
| **P2** | wytrzymałość: kompensacja, odzysk, DLQ, retencja (faza P3) |
| **P3** | wygaszenie v1, obserwacja, dokumentacja (fazy P4–P5) |

| status | znaczenie |
|---|---|
| `open` | nierozpoczęte |
| `wip` | w toku |
| `blocked` | zablokowane, opisz czym |
| `finished` | zrobione |

| ścieżka | zakres |
|---|---|
| **K** — Kontrakty i fundamenty | słownik, parser, protokół sagi, kody błędu, agregator Mavena |
| **S** — Saga i sesja | conductor: encja sesji, maszyna stanów, REST v2, polityka autonomii, transport |
| **M** — Magazyn wierszy | staging: kontrakt R, encja wiersza, walidacja, grupowanie |
| **Z** — Zapis do cash flow | writer: kategorie z planu, import, wycofanie — jedyny moduł piszący do cashflow |
| **L** — Klasyfikacja | worker AI: pyta kontraktu F66, cache odpowiedzi, odwzorowanie na grupy |
| **R** — Rozstrzyganie kategorii | drabina w jednej kopii, plan kategorii, nauka i zapominanie |
| **W** — Wytrzymałość | ponowienia, kompensacja per faza, odzysk po awarii, DLQ, retencja |
| **T** — Testy i reguły | moduł integracyjny, reguły architektoniczne, przepływy end-to-end |
| **U** — Interfejs użytkownika | ekrany, polling, decyzje i ścieżki porażki — projekt w specyfikacji 12 |
| **X** — Wygaszenie v1 i obserwacja | metody w cashflow-api, topic faktów, usunięcie starego modułu, dokumentacja |

## Postęp

Przeliczane skryptem. Nie edytuj ręcznie.

| | P0 | P1 | P2 | P3 | razem |
|---|---|---|---|---|---|
| `finished` | 37 | 4 | 2 | 0 | **43** |
| `open` | 1 | 38 | 16 | 5 | **60** |
| **razem** | 38 | 42 | 18 | 5 | **103** |

## Gotowe do wzięcia

Zadania otwarte, których **wszystkie zależności są zrobione**.

| # | prio | zadanie | odblokowuje |
|---|---|---|---|
| **S13** | P0 | Tabela przejść sagi jako dokument, nie tylko nazwy testów | — |
| **L1** | P1 | Worker klasyfikacji i mapowanie na kontrakt silnika | L2, L3, L4 |
| **M12** | P1 | Autoryzacja, storno i rozliczenie to jedna płatność | — |
| **M14** | P1 | Pusty kontrahent: opłata banku nie ma drugiej strony | — |
| **M6** | P1 | Chunkowanie polecenia walidacji | T9 |
| **R3** | P1 | Przebieg pierwszy: darmowa drabina bez modelu | R4 |
| **R5** | P1 | Plan kategorii: rodzice przed dziećmi | R10 |
| **R9** | P1 | Generyczne kategorie banku nie są dopasowaniem | — |
| **S11** | P1 | Podgląd wierszy sesji przez staging-api | — |
| **S15** | P1 | Endpoint przerwania sesji | U7 |
| **S17** | P1 | Tryb sesji: backfill czy dowgranie | S18, S20, U8, X8 |
| **S19** | P1 | Osiemnasta kolumna: saldo po operacji | S18 |
| **S8** | P1 | AutonomyPolicy i filtr istotności | S9, S16 |
| **T10** | P1 | Test słownika klasyfikacji wobec adaptera | — |
| **T12** | P1 | Zegar testowy rodziny: stały i przesuwalny | — |
| **U1** | P1 | Ekran startu i trzy odmowy wejściowe | — |
| **U2** | P1 | Warstwa pollingu i jedno źródło stanu | U3, U4, U5, U6, U7 |
| **X1** | P1 | recategorize: dziś NIE MA jak poprawić kategorii importu | — |
| **X9** | P1 | confirmBalance w cashflow-api | S18 |
| **Z3** | P1 | Wycofanie importu z prawdziwymi liczbami | W2 |
| **M9** | P2 | Która data rządzi miesiącem transakcji | — |
| **R11** | P2 | Jeden język nazw kategorii, razem z promptami | — |
| **R7** | P2 | Zapominanie: pierwszy konsument forget | W2 |
| **W1** | P2 | Ponowienia, backoff i rozróżnienie FAILED/REJECTED | W3 |
| **W4** | P2 | DLQ dla poleceń i odpowiedzi | X3 |
| **W5** | P2 | Częściowy import i raport odrzutów | U6 |
| **W6** | P2 | Retencja: dane znikają, rekord procesu zostaje | — |
| **X6** | P3 | Lista kontrolna parytetu v1 do v2 | — |

## Zadania według ścieżek

### K — Kontrakty i fundamenty

| # | prio | status | zadanie | zależy od | odblokowuje |
|---|---|---|---|---|---|
| **K1** | P0 | **finished** | Analiza stanu obecnego i projekt sagi z conductorem | — | K2 |
| **K2** | P0 | **finished** | Specyfikacje per moduł: kontrakty, metody, testy | K1 | K3 |
| **K3** | P0 | **finished** | Audyt granic artefaktów i potwierdzenie /api/v2 | K2 | K4, K9, K12, X7 |
| **K4** | P0 | **finished** | Agregator vidulum-app-ingestion i miejsce w reaktorze | K3 | K5, K7 |
| **K5** | P0 | **finished** | ingestion-canonical: słownik wiersza i GroupKey | K4 | K6, K8, K11, S19, T10 |
| **K6** | P0 | **finished** | ingestion-intake: parser CSV bez Springa | K5 | S4 |
| **K7** | P0 | **finished** | Protokół: SagaInstruction, StepReply, typy wartości | K4 | K8, K13, K14, M1, R1, S1 |
| **K8** | P0 | **finished** | Dwanaście poleceń sagi i dwanaście gniazd | K5, K7 | K10, K11, L1, M3, M5, R2, S2, S12, Z1 |
| **K9** | P0 | **finished** | Osiem ErrorCode w shared-kernel jednym commitem | K3 | K15, M7 |
| **K10** | P0 | **finished** | Testy kontraktowe protokołu | K8 | — |
| **K11** | P0 | **finished** | GroupKey zgodny z ContextMapping silnika | K5, K8 | L3, M4 |
| **K12** | P0 | **finished** | Fixture kanoniczny dla dwóch banków | K3 | T1 |
| **K13** | P0 | **finished** | Katalog kluczy konfiguracyjnych z wartościami domyślnymi | K7 | — |
| **K14** | P0 | **finished** | Dopełnienie pól typów wyników kroków | K7 | — |
| **K15** | P1 | **finished** | Money.plus i minus nie pilnują waluty | K9 | — |

### S — Saga i sesja

| # | prio | status | zadanie | zależy od | odblokowuje |
|---|---|---|---|---|---|
| **S1** | P0 | **finished** | Encja sesji: jedna maszyna stanów z FAILED | K7 | S2, S4, T8, W6 |
| **S2** | P0 | **finished** | IngestionSaga jako czysta funkcja | K8, S1 | L4, S3, S6, S8, S13, W2 |
| **S3** | P0 | **finished** | StepDispatcher in-process i przełącznik transportu | S2 | S6, S12 |
| **S4** | P0 | **finished** | Start sesji: pre-flight, parsowanie, idempotencja po sha256 | K6, S1 | S5, S7, S17 |
| **S5** | P0 | **finished** | REST v2: start, widok sesji, lista | S4 | S9, S11, S15, T11, U1, U2, W5 |
| **S6** | P0 | **finished** | Odbiór odpowiedzi kroków i idempotencja | S2, S3 | S12, W1 |
| **S7** | P0 | **finished** | Jedna aktywna sesja na cash flow w fazie SETUP | S4 | U1 |
| **S8** | P1 | `open` | AutonomyPolicy i filtr istotności | S2 | S9, S16 |
| **S9** | P1 | `open` | Decyzje usera w jednym żądaniu | S5, S8 | R6, S10, T4, U4 |
| **S10** | P1 | `open` | TTL decyzji: polityka zamiast utraty uploadu | S9 | U7 |
| **S11** | P1 | `open` | Podgląd wierszy sesji przez staging-api | M2, S5 | — |
| **S12** | P0 | **finished** | Kafka: topici poleceń, topic odpowiedzi, dispatcher | K8, S3, S6 | T1, T9, W4, Z4 |
| **S13** | P0 | `open` | Tabela przejść sagi jako dokument, nie tylko nazwy testów | S2 | — |
| **S15** | P1 | `open` | Endpoint przerwania sesji | S5 | U7 |
| **S16** | P1 | `open` | Jaki procent wartości pokryły zadane pytania | S8 | U4 |
| **S17** | P1 | `open` | Tryb sesji: backfill czy dowgranie | S4 | S18, S20, U8, X8 |
| **S18** | P1 | `open` | Wyrównanie salda na koniec każdego wgrania | S17, S19, S20, X9 | U9 |
| **S19** | P1 | `open` | Osiemnasta kolumna: saldo po operacji | K5 | S18 |
| **S20** | P1 | `open` | Pokrycie danych: luki, nachodzenie, zapełnianie | S17 | S18, U10 |

### M — Magazyn wierszy

| # | prio | status | zadanie | zależy od | odblokowuje |
|---|---|---|---|---|---|
| **M1** | P0 | **finished** | Kontrakt magazynu wierszy, tylko do czytania | K7 | L1, M2, Z1 |
| **M2** | P0 | **finished** | Encja wiersza, indeksy, TTL, cleaner | M1 | M3, M5, S11, T8, W6, Z2 |
| **M3** | P0 | **finished** | Walidacja wiersza w jednej, zamrożonej kolejności | K8, M2 | M4, M6, M7, M8, M9, M14, T1, T5, U3 |
| **M4** | P0 | **finished** | Grupowanie wierszy i udział w wartości | K11, M3 | M12, Z4 |
| **M5** | P0 | **finished** | Zastosowanie rozstrzygnięcia, oznaczenie importu, kasowanie | K8, M2 | W2, Z4 |
| **M6** | P1 | `open` | Chunkowanie polecenia walidacji | M3 | T9 |
| **M7** | P0 | **finished** | Waluta wiersza wobec waluty cash flow | K9, M3, X7 | — |
| **M8** | P0 | **finished** | Wyciąg musi należeć do tego cash flow | M3, X7 | — |
| **M9** | P2 | `open` | Która data rządzi miesiącem transakcji | M3 | — |
| **M12** | P1 | `open` | Autoryzacja, storno i rozliczenie to jedna płatność | M4 | — |
| **M14** | P1 | `open` | Pusty kontrahent: opłata banku nie ma drugiej strony | M3 | — |

### Z — Zapis do cash flow

| # | prio | status | zadanie | zależy od | odblokowuje |
|---|---|---|---|---|---|
| **Z1** | P0 | **finished** | Tworzenie kategorii jako osobny, nieprzemilczany krok | K8, M1 | Z2, Z3 |
| **Z2** | P0 | **finished** | Import wierszy do cash flow z postępem | M2, Z1 | T1, U5, W5, Z4 |
| **Z3** | P1 | `open` | Wycofanie importu z prawdziwymi liczbami | Z1 | W2 |
| **Z4** | P0 | **finished** | Pierwszy import end-to-end bez pytań (AUTOPILOT) | M4, M5, S12, Z2 | T3 |

### L — Klasyfikacja

| # | prio | status | zadanie | zależy od | odblokowuje |
|---|---|---|---|---|---|
| **L1** | P1 | `open` | Worker klasyfikacji i mapowanie na kontrakt silnika | K8, M1 | L2, L3, L4 |
| **L2** | P1 | `open` | Cache odpowiedzi modelu z czyszczeniem | L1 | T8 |
| **L3** | P1 | `open` | Odwzorowanie odpowiedzi silnika na grupy | K11, L1 | R4 |
| **L4** | P1 | `open` | Porażka klasyfikacji nie zabiera importu | L1, S2 | T6 |

### R — Rozstrzyganie kategorii

| # | prio | status | zadanie | zależy od | odblokowuje |
|---|---|---|---|---|---|
| **R1** | P1 | **finished** | Moduł rozstrzygania i trwałe mapowania | K7 | R2, R6, R7, T8 |
| **R2** | P1 | **finished** | CategoryLadder: sześć priorytetów w jednej kopii | K8, R1 | R3, R5, R9 |
| **R3** | P1 | `open` | Przebieg pierwszy: darmowa drabina bez modelu | R2 | R4 |
| **R4** | P1 | `open` | Przebieg drugi z sugestiami i progami | L3, R3 | R8, T4 |
| **R5** | P1 | `open` | Plan kategorii: rodzice przed dziećmi | R2 | R10 |
| **R6** | P1 | `open` | Nauka z decyzji człowieka | R1, S9 | R8 |
| **R7** | P2 | `open` | Zapominanie: pierwszy konsument forget | R1 | W2 |
| **R8** | P1 | `open` | Drugi upload tego samego banku nie pyta o nic | R4, R6 | — |
| **R9** | P1 | `open` | Generyczne kategorie banku nie są dopasowaniem | R2 | — |
| **R10** | P2 | `open` | Próg tworzenia nowej kategorii dla ogona | R5 | — |
| **R11** | P2 | `open` | Jeden język nazw kategorii, razem z promptami | — | — |

### W — Wytrzymałość

| # | prio | status | zadanie | zależy od | odblokowuje |
|---|---|---|---|---|---|
| **W1** | P2 | `open` | Ponowienia, backoff i rozróżnienie FAILED/REJECTED | S6 | W3 |
| **W2** | P2 | `open` | Łańcuch kompensacji per faza | M5, R7, S2, Z3 | T6, U6, X2 |
| **W3** | P2 | `open` | Odzysk po awarii: krok bez odpowiedzi | W1 | T7 |
| **W4** | P2 | `open` | DLQ dla poleceń i odpowiedzi | S12 | X3 |
| **W5** | P2 | `open` | Częściowy import i raport odrzutów | S5, Z2 | U6 |
| **W6** | P2 | `open` | Retencja: dane znikają, rekord procesu zostaje | M2, S1 | — |

### T — Testy i reguły

| # | prio | status | zadanie | zależy od | odblokowuje |
|---|---|---|---|---|---|
| **T1** | P0 | **finished** | Moduł testów integracyjnych i jego baza | K12, M3, S12, Z2 | T2, T3, T4, T5, T6, T7, T8, T9, T10, T11, T12 |
| **T2** | P0 | **finished** | Reguły architektoniczne rodziny, zero zwolnień | T1 | — |
| **T3** | P0 | **finished** | Przepływ udany: AUTOPILOT na 402 wierszach | T1, Z4 | X1, X4 |
| **T4** | P1 | `open` | Przepływ z decyzjami: ≤7 pytań, jedno żądanie | R4, S9, T1 | X4 |
| **T5** | P1 | **finished** | Walidacja i odmowy na działającym serwerze | M3, T1 | X4, X6 |
| **T6** | P2 | `open` | Porażki i kompensacja end-to-end | L4, T1, W2 | X4 |
| **T7** | P2 | `open` | Odzysk po zgubionej odpowiedzi | T1, W3 | — |
| **T8** | P1 | `open` | Storage: indeksy, wersje, cleanery | L2, M2, R1, S1, T1 | — |
| **T9** | P1 | `open` | Kafka jako kontrakt i parytet transportów | M6, S12, T1 | — |
| **T10** | P1 | `open` | Test słownika klasyfikacji wobec adaptera | K5, T1 | — |
| **T11** | P0 | **finished** | Bootstrap: wiring, zależności, cleanery | S5, T1 | — |
| **T12** | P1 | `open` | Zegar testowy rodziny: stały i przesuwalny | T1 | — |
| **T13** | P2 | **finished** | Atrapy kontraktu cash flow: najpierw jedna, potem żadna | — | — |

### U — Interfejs użytkownika

| # | prio | status | zadanie | zależy od | odblokowuje |
|---|---|---|---|---|---|
| **U1** | P1 | `open` | Ekran startu i trzy odmowy wejściowe | S5, S7 | — |
| **U2** | P1 | `open` | Warstwa pollingu i jedno źródło stanu | S5 | U3, U4, U5, U6, U7 |
| **U3** | P1 | `open` | Ekran przetwarzania z krokami i odrzutami | M3, U2 | — |
| **U4** | P1 | `open` | Ekran decyzji: jeden ekran, jedno żądanie | S9, S16, U2 | — |
| **U5** | P1 | `open` | Ekran importu, sukcesu i atestacji | U2, Z2 | U8, U9, U10 |
| **U6** | P2 | `open` | Ekrany porażki, importu częściowego i kompensacji | U2, W2, W5 | — |
| **U7** | P2 | `open` | Sesja zamknięta: TTL, przerwanie, wygaśnięcie | S10, S15, U2 | — |
| **U8** | P2 | `open` | Ekrany trybu ciągłego | S17, U5 | — |
| **U9** | P1 | `open` | Ekran potwierdzenia salda i wyrównania | S18, U5 | — |
| **U10** | P2 | `open` | Oś pokrycia danych | S20, U5 | — |

### X — Wygaszenie v1 i obserwacja

| # | prio | status | zadanie | zależy od | odblokowuje |
|---|---|---|---|---|---|
| **X1** | P1 | `open` | recategorize: dziś NIE MA jak poprawić kategorii importu | T3 | — |
| **X2** | P1 | `open` | deleteImported w cashflow-api → kompensacja selektywna | W2 | — |
| **X3** | P3 | `open` | Topic faktów i pierwszy konsument w reaktorze | W4 | — |
| **X4** | P3 | `open` | Parytet z v1 i wyłączenie bank-data-ingestion | T3, T4, T5, T6 | X5 |
| **X5** | P3 | `open` | Dokumentacja: CLAUDE.md i przewodnik manualny | X4 | — |
| **X6** | P3 | `open` | Lista kontrolna parytetu v1 do v2 | T5 | — |
| **X7** | P0 | **finished** | Rachunek bankowy w kontrakcie cashflow | K3 | M7, M8, X9 |
| **X8** | P3 | `open` | Endpoint atestacji miesiąca — opcjonalny po S18 | S17 | — |
| **X9** | P1 | `open` | confirmBalance w cashflow-api | X7 | S18 |
| **X10** | P2 | **finished** | Porządek w CashFlowModuleApi: jedna nazwa, cztery klastry | — | — |

## Opisy zadań

Po jednym bloku na zadanie: tytuł gotowy do PR, opis, definicja ukończenia, pliki i wskazanie
specyfikacji. Kolumna „zadanie" w tabelach wyżej to skrót tego samego.

### K1 · Analiza stanu obecnego i projekt sagi z conductorem

**PR:** `docs: analiza bank-data-ingestion i projekt data-ingestion-conductor`  
**Priorytet:** P0 · **Status:** **finished** · **Zależy od:** — · **Odblokowuje:** K2

Pomiar dzisiejszego przepływu (encje, trzy równoległe maszyny stanów, 7 żądań usera, 6 scenariuszy porażki) i projekt nowego: saga w trybie orkiestracji, conductor jako właściciel jedynego rekordu procesu, redukcja interakcji do 2 żądań i ≤7 decyzji.

**Definicja ukończenia:**
- dokument z częściami I–III i trzema diagramami sekwencji
- liczby wzięte z kodu, nie z pamięci

**Pliki:** `docs/features-backlog/2026-10-24-data-ingestion-conductor-saga.md`
**Specyfikacja:** —

### K2 · Specyfikacje per moduł: kontrakty, metody, testy

**PR:** `docs: specyfikacje dziesięciu artefaktów rodziny ingestion`  
**Priorytet:** P0 · **Status:** **finished** · **Zależy od:** K1 · **Odblokowuje:** K3

Jeden plik na artefakt: co posiada, jaki ma kontrakt, jakie testy i na którym poziomie, czego w nim nie ma i gdzie to jest. Plus osobny plik z testami integracyjnymi całego przepływu.

**Definicja ukończenia:**
- 10 plików w katalogu projektowym
- każdy scenariusz testowy ma given → then

**Pliki:** `docs/features-backlog/ingestion-conductor-design/00-index.md`
**Specyfikacja:** —

### K3 · Audyt granic artefaktów i potwierdzenie /api/v2

**PR:** `docs: audyt granic rodziny ingestion zmierzony na kodzie`  
**Priorytet:** P0 · **Status:** **finished** · **Zależy od:** K2 · **Odblokowuje:** K4, K9, K12, X7

Dziesięć krawędzi między sekcjami policzonych plik po pliku, wywołania kontraktów zmapowane na nowych właścicieli. Unieważnił jedną granicę z projektu (klasyfikacja nie może dostawać samych grup, bo kontrakt F66 bierze transakcje) i potwierdził prefiks /api/v2 bez zmian w shared-kernelu.

**Definicja ukończenia:**
- sześć poprawek naniesionych w specyfikacjach
- dokument główny uspójniony, zero sprzeczności

**Pliki:** `docs/features-backlog/ingestion-conductor-design/10-granice-artefaktow.md`
**Specyfikacja:** —

### K4 · Agregator vidulum-app-ingestion i miejsce w reaktorze

**PR:** `build: agregator vidulum-app-ingestion z dziesięcioma modułami`  
**Priorytet:** P0 · **Status:** **finished** · **Zależy od:** K3 · **Odblokowuje:** K5, K7

Pom-packaged agregator obok market/ i wealth/, z opisem mówiącym, co trzyma rodzinę razem. Moduły puste, ale reaktor policzony: po vidulum-app-cashflow, przed vidulum-cashflow-tests.

**Definicja ukończenia:**
- `./mvnw -f vidulum-app-ingestion/pom.xml validate` przechodzi
- agregator nie jest parentem — moduły dziedziczą z roota

**Pliki:** `vidulum-app-ingestion/pom.xml`, `pom.xml`
**Specyfikacja:** [10](ingestion-conductor-design/10-granice-artefaktow.md) §8

### K5 · ingestion-canonical: słownik wiersza i GroupKey

**PR:** `feat(ingestion): słownik wiersza kanonicznego jako osobny artefakt`  
**Priorytet:** P0 · **Status:** **finished** · **Zależy od:** K4 · **Odblokowuje:** K6, K8, K11, S19, T10

CanonicalRow z 17 polami i metodami effective*, TransactionClassification, PaymentMethod, CanonicalColumns oraz GroupKey — jednostka pracy całego pipeline'u. Bez Springa, bez storage, dwie zależności.

**Definicja ukończenia:**
- 17 testów jednostkowych, trzy z pętlą po values()
- money() pilnuje skali BigDecimal
- moduł nie ma w classpathie niczego z rodziny ingestion

**Pliki:** `vidulum-app-ingestion/ingestion-canonical/`
**Specyfikacja:** [01](ingestion-conductor-design/01-ingestion-canonical.md)

### K6 · ingestion-intake: parser CSV bez Springa

**PR:** `feat(ingestion): parser kanonicznego CSV jako liść bez Springa`  
**Priorytet:** P0 · **Status:** **finished** · **Zależy od:** K5 · **Odblokowuje:** S4

CanonicalCsvParser.parse(byte[], Charset) zamiast MultipartFile, błąd wiersza jako pozycja w errors[] a nie wyjątek, deterministyczne nadanie bankTransactionId gdy go nie ma. Heurystyka polskich typów operacji przenosi się tu ze słownika.

**Definicja ukończenia:**
- 25 testów, w tym plik złoty 402-wierszowy
- zły wiersz nie zabiera 401 pozostałych
- to samo wejście dwa razy → to samo id
- ROZSTRZYGNIĘTE 2026-12-18, inaczej niż przewidywała ta uwaga: skrót bierze WSZYSTKIE 17 kolumn, nie saldo i nie numer linii. Zmierzone na obu fixture'ach — przepis `operationDate|amount|currency|name` zlepia 17 wierszy Nest i 19 Pekao (nie 30), a pełny wiersz zlepia **zero** na 1193. Numer linii odpada, bo nie jest własnością transakcji: przy nachodzących zakresach (`shouldAcceptOverlappingDateRanges`) ten sam przelew stoi w innej linii i wszystkie 61 duplikatów wyglądałoby na nowe. Saldo odpada, bo to dopiero S19, a Pekao go nie publikuje. Dla wierszy identycznych we wszystkich 17 kolumnach doklejana jest kolejność wystąpienia

**Pliki:** `vidulum-app-ingestion/ingestion-intake/`
**Specyfikacja:** [02](ingestion-conductor-design/02-ingestion-intake.md)

### K7 · Protokół: SagaInstruction, StepReply, typy wartości

**PR:** `feat(ingestion): protokół sagi — koperty i typy wartości`  
**Priorytet:** P0 · **Status:** **finished** · **Zależy od:** K4 · **Odblokowuje:** K8, K13, K14, M1, R1, S1

SagaInstruction z instructionId i attempt, jedna koperta StepReply dla wszystkich kroków, sealed StepOutcome, rozróżnienie FAILED/REJECTED oraz typy grup i kategorii: GroupSummary, Resolution, CategoryPlan, Option, CategorySnapshot.

**Definicja ukończenia:**
- kontrakt bez Springa, trzy zależności
- CategorySnapshot nosi tylko to, czego potrzebuje drabina

**Pliki:** `vidulum-app-ingestion/ingestion-conductor-api/`
**Specyfikacja:** [03](ingestion-conductor-design/03-ingestion-conductor-api.md)

### K8 · Dwanaście poleceń sagi i dwanaście gniazd

**PR:** `feat(ingestion): polecenia kroków i gniazda dla workerów`  
**Priorytet:** P0 · **Status:** **finished** · **Zależy od:** K5, K7 · **Odblokowuje:** K10, K11, L1, M3, M5, R2, S2, S12, Z1

Polecenie na krok plus interfejs gniazda ze stałymi TOPIC i CONTAINER_FACTORY — wzorzec TradeConfirmedHandler. Conductor deklaruje gniazda, workerzy je implementują; kształtem to ModuleSpi, nie ModuleApi.

**Definicja ukończenia:**
- **12** par polecenie/gniazdo. Tytuł mówił „jedenaście" do 2026-12-18 — liczba sprzed dopisania `CONFIRM_BALANCE` (S18/S19, 2026-10-24). `PARSE` świadomie nie ma ani polecenia, ani gniazda: intake jest liściem bez Springa, więc conductor woła go w procesie. §10 dokumentu nadrzędnego wymienia dokładnie te 12
- topici unikalne i zgodne z konwencją ingestion.cmd.*
- żadnej koperty z Map<String,String>
- **nazwy poprawione 2026-12-20:** `StepCommand` → `SagaInstruction`, rekordy bez sufiksu
  (`ValidateRows`, nie `ValidateRowsCommand`), polecenie mieszka w pakiecie razem ze swoim gniazdem
  (`api/saga/validate_rows/`). Powód policzalny: `Command` z `shared.cqrs` jest w 181 plikach, więc to
  saga dostała własne słowo, nie CQRS techniczny sufiks. Konwencja w `00-index.md` jest **odwrócona**
  wobec pierwotnej
- **gniazda noszą własny marker:** `SagaInstructionHandler extends ModuleEventHandler`, bez ani jednej
  metody — żeby „do czego saga wysyła pracę" było jednym `Ctrl+H`, a nie zgadywaniem po przyrostku.
  `StepReplyHandler` celowo go **nie** nosi: strzałka leci w drugą stronę

**Pliki:** `vidulum-app-ingestion/ingestion-conductor-api/`
**Specyfikacja:** [03](ingestion-conductor-design/03-ingestion-conductor-api.md)

### K9 · Osiem ErrorCode w shared-kernel jednym commitem

**PR:** `feat(shared-kernel): osiem kodów błędu dla ingestion v2`  
**Priorytet:** P0 · **Status:** **finished** · **Zależy od:** K3 · **Odblokowuje:** K15, M7

ErrorHttpHandler siedzi w shared-kernelu i mapuje BusinessException.getErrorCode(), więc każdy nowy kod to zmiana shared-kernela, czyli pełny przebieg reaktora. Osiem kodów po jednym na moduł to osiem przebiegów zamiast jednego — stąd jeden commit na początku.

**Definicja ukończenia:**
- osiem stałych z właściwymi statusami HTTP — tyle, ile wylicza [10](ingestion-conductor-design/10-granice-artefaktow.md) §6. Tytuł mówił „siedem" do 2026-12-18, przy założeniu że ósmą jest `CASHFLOW_CURRENCY_MISMATCH` z X7; zmierzone stała po stałej: tamten kod **nie jest** na liście §6 (siedzi w sekcji CashFlow) i **żadnego** z ośmiu nie było w enumie
- `./mvnw clean test` cały reaktor zielony, raz

**Pliki:** `vidulum-shared-kernel/src/main/java/com/multi/vidulum/common/error/ErrorCode.java`
**Specyfikacja:** [10](ingestion-conductor-design/10-granice-artefaktow.md) §6

### K10 · Testy kontraktowe protokołu

**PR:** `test(ingestion): testy kontraktowe protokołu sagi`  
**Priorytet:** P0 · **Status:** **finished** · **Zależy od:** K8 · **Odblokowuje:** —

Refleksyjne i serializacyjne: każde polecenie jest rekordem implementującym SagaInstruction, topici unikalne, StepOutcome wyczerpuje kroki, Money przechodzi round-trip Jacksona ze skalą, ZonedDateTime ze strefą i godziną.

**Definicja ukończenia:**
- 16 przypadków — dowiezione razem z K7/K8 2026-12-18: 23 metody testowe (46 przypadków po rozwinięciu parametrów) pokrywające **wszystkie 16** nazwanych w specyfikacji 03, plus siedem, które wyszły z czterech znalezionych defektów kontraktu
- round-trip 1234.50 zachowuje equals, nie tylko compareTo — i przy okazji zmierzone, że ratuje go **typ pola**, a nie `USE_BIG_DECIMAL_FOR_FLOATS`; co naprawdę ginie, to strefa czasowa, i trzeba trzech ustawień (Dziennik 2026-12-18)
- dopisane 2026-12-20: `everyInstructionSocketCarriesTheSagaMarkerAndTheReplySocketDoesNot` — **obie
  połowy**, bo bez tej drugiej trzynaste gniazdo dałoby się dodać bez powiedzenia, w którą stronę
  patrzy. Przy okazji wyszło, że `handlers()` szukało gniazd po podtypach `ModuleEventHandler` i
  złapało sam marker; poprawka to nie wyjątek z nazwą klasy, tylko „gniazdo ma co odpowiadać"
  (`getDeclaredMethods().length > 0`) — marker nie deklaruje metody i to właśnie czyni go markerem

**Pliki:** `vidulum-app-ingestion/ingestion-conductor-api/src/test/`
**Specyfikacja:** [03](ingestion-conductor-design/03-ingestion-conductor-api.md)

### K11 · GroupKey zgodny z ContextMapping silnika

**PR:** `test(ingestion): zgodność GroupKey z kluczem odpowiedzi silnika`  
**Priorytet:** P0 · **Status:** **finished** · **Zależy od:** K5, K8 · **Odblokowuje:** L3, M4

Silnik kategoryzacji grupuje po effectiveMerchant() i odpowiada ContextMapping kluczowanym parą (pattern, bankCategory). Komponent merchanta w GroupKey musi być tym samym, inaczej odwzorowanie odpowiedzi na grupy jest stratne.

**Definicja ukończenia:**
- test wiąże klucz grupy z kluczem ContextMapping — **spełnione**: `(pattern, bankCategory, type)`
  odtwarza `MERCHANT|…`, pusta kategoria banku to po obu stronach ten sam `""`, a separator w patternie
  nie podrabia komponentów
- AutoCategorizableSuggestion ↔ CLASS|WORD — **spełnione i wyczerpująco**: `@EnumSource` z wykluczeniem
  `MERCHANT` i `UNKNOWN`, plus osobny test, że ta lista wykluczeń znaczy dokładnie to samo co
  `isAutoCategorizeable()`. Pierwsza wersja pomijała te dwa słowa wczesnym `return`, przez co dwa
  przebiegi **nic nie asertowały** — zielone i ślepe
- ponad DoD: **druga połowa, ta która się nie zgadza.** ZMIERZONE w kodzie silnika:
  `PatternDeduplicator` grupuje po `normalizer.normalize(effectiveMerchant())`, a `GroupKey.ofMerchant`
  bierze `effectiveMerchant()` surowo. `TransactionNameNormalizer` podnosi do wielkich liter i wycina
  numery kont, daty, adresy, miasta, kody pocztowe i godziny. **Normalizator siedzi w implementacji, nie
  w kontrakcie**, więc ingestion nie potrafi odtworzyć patternu — i to jest zmierzony powód, dla którego
  **L3 ma dopasowywać odpowiedź do kluczy, które już trzyma, a nie przeliczać klucz**, tolerancyjnie i
  raportując sugestię bez pasującej grupy
- **plik nie tam, gdzie zapowiadało zadanie:** test stoi w `ingestion-classification`, nie w
  `ingestion-canonical`. Tylko ten moduł ma powód widzieć **oba** słowniki, bo to on tłumaczy między
  nimi (L3). Canonical jest liściem z dwiema zależnościami i dokładanie mu kontraktu silnika, choćby w
  zakresie `test`, poszerzyłoby go dla testu o cudzy typ. Przy okazji moduł dostał swoje pierwsze dwie
  zależności — te same, których i tak potrzebują L1 i L3

**Pliki:** `vidulum-app-ingestion/ingestion-classification/src/test/`
**Specyfikacja:** [10](ingestion-conductor-design/10-granice-artefaktow.md) §4

### K12 · Fixture kanoniczny dla dwóch banków

**PR:** `test(ingestion): fixture kanonicznego CSV dla Nest i Pekao`  
**Priorytet:** P0 · **Status:** **finished** · **Zależy od:** K3 · **Odblokowuje:** T1

Pliku kanonicznego 17-kolumnowego nie było w repo wcale (ten w zasobach jest SUROWY, a jedyny kanoniczny miał 23 wiersze i 11 kolumn), a specyfikacje 02 i 09 na nim stały. Rozstrzygnięcie: transformator regułowy w tools/fixtures/ zamiast przebiegu przez model — determinizm zamiast rachunku za tokeny — plus generator przez prawdziwy adapter, włączany kluczem, na kiedyś.

**Definicja ukończenia:**
- nestbank-canonical.csv 402 wiersze, pekao-canonical.csv 791 wierszy, oba 17 kolumn
- sumy Nest zgodne CO DO GROSZA z metadanymi wyciągu: 1217096.34 i -1141912.03
- CanonicalFixtureMatchesRawStatementTest pinuje oba pliki wobec surowych wyciągów (4 testy)
- CanonicalCsvFixtureGenerator gotowy na klucz, pomijany bez niego
- README obok fixture'u: proweniencja, zmierzone właściwości i świadome braki

**Pliki:** `tools/fixtures/make_canonical_csv.py`, `vidulum-cashflow-tests/src/test/resources/canonical/`
**Specyfikacja:** [02](ingestion-conductor-design/02-ingestion-intake.md)

### K13 · Katalog kluczy konfiguracyjnych z wartościami domyślnymi

**PR:** `docs(ingestion): wszystkie klucze konfiguracyjne rodziny w jednym miejscu`  
**Priorytet:** P0 · **Status:** **finished (2026-12-29)** · **Zależy od:** K7 · **Odblokowuje:** —

Na 247 KB projektu nazwany jest jeden klucz: vidulum.ingestion.step.transport. Brakuje nazw i domyślnych dla progów polityki, maxQuestions, TTL decyzji, maxAttempts, backoffu, deadline kroku, progressEvery, rozmiaru chunka, TTL wierszy, retencji sesji, okna rollbacku oraz partycji i retencji topiców.

**ODHACZONE PRZEDWCZEŚNIE 2026-12-29, status cofnięty tego samego dnia.** Wszystkie cztery punkty DoD
były formalnie spełnione — tabela, klasa właściwości, test, ekstrakcja — a mimo to **cel zadania nie**:
`IngestionProperties` **nie był czytany przez nic w produkcji i nie był nawet beanem** (brak
`@EnableConfigurationProperties` i `@ConfigurationPropertiesScan`), a `StepFailurePolicy` powstawał jako
`new StepFailurePolicy()`, czyli zawsze z domyślnymi. Wpisanie `vidulum.ingestion.step.max-attempts: 9`
do yml nie zmieniłoby niczego.

**To jest ten sam wzorzec, który ta tablica katalogowała przez cały tydzień — blokada napisana, klucza
nikt nie przekręca — tym razem popełniony przeze mnie.** Kolumna „kto czyta" wymieniała klasy czytające
**stałe**, nie klucze. Reguła stąd: **punkt DoD „tabela klucz → kto czyta" jest spełniony dopiero wtedy,
gdy ta kolumna jest prawdziwa** — a nie gdy wymienia klasę, która czytałaby, gdyby ktoś ją podłączył.

**Definicja ukończenia:**
- ✅ **tabela klucz → typ → domyślna → kto czyta** — 17 kluczy w specyfikacji 04, w czterech grupach
  (`step`, `rows`, `session`, `policy`). **Trzy oznaczone wprost jako „bez czytelnika"** zamiast
  pominięte: retencja topiców (S12 nazwało partycje i repliki, retencję zostawiło), retencja sesji (W6) i
  rozmiar chunka do czasu M6. **Klucz bez czytelnika jest widoczny; nastawa bez nazwy nie jest**
- ✅ **`IngestionProperties` jako `@ConfigurationProperties("vidulum.ingestion")`** — rekord z
  `@DefaultValue` przy każdym polu. Domyślne to **wartości, których kod już używał**, nie nowe opinie:
  gdzie istniała stała, jej liczba przeniosła się bez zmiany
- ✅ **test, nie zależność** — `IngestionPropertiesDefaultsTest` (5 przypadków). `AutonomyPolicy` jest w
  **domenie**, właściwości w **infrastrukturze**, więc polityka nie może ich czytać bez odwrócenia
  kierunku, na którym ta rodzina stoi. Liczby są zapisane dwa razy celowo, a duplikację unieszkodliwia
  test — dokładnie jak `TransactionClassificationVocabularyTest` robi to ze słownikiem dzielonym przez
  granicę tekstową. **Duplikacja przez granicę wymaga testu, nie modułu**
- ✅ **sabotaż:** podniesienie `step.max-attempts` w katalogu do 5 przy trójce w sadze wywala test. Bez
  tego ktoś mógłby zmienić jedno i zostawić drugie, a liczba ponowień nie ogłasza się sama w produkcji
- **`application.yml` celowo pusty dla tej rodziny.** Boot wiąże domyślne z kodu, gdy klucza brak, więc yml
  pozostaje listą tego, co **ten deployment zmienia**, a nie kopią katalogu. Powód jest w repo zmierzony:
  property, którego nikt nie ustawiał, z `matchIfMissing = true` na adapterze HTTP, kazało aplikacji
  tworzyć kategorie przez własne endpointy po pętli zwrotnej — a każdy test to nadpisywał, więc nikt nie
  zauważył. **Domyślna żyjąca w jednym miejscu nie może się z sobą nie zgadzać**
- ✅ **ZROBIONE: katalog jest czytany.** `@EnableConfigurationProperties(IngestionProperties.class)` plus
  bean sagi biorący właściwości — siedem z dwunastu kluczy zmienia dziś zachowanie. `ConfiguredSagaTest`
  dowodzi tego **przez kontekst**, bo wiązanie w izolacji tego nie dowodzi: sabotaż (powrót beana do
  `new IngestionSaga()`) wywala 3 z 4 jego przypadków, a `IngestionPropertiesDefaultsTest` przechodzi
  wtedy dalej
- ✅ **tabela mówi prawdę:** ✅ przy siedmiu podłączonych, ⛔ przy pięciu, każdy z powodem i zadaniem, które
  go ruszy (M6, W6, S8). **Punkt „tabela klucz → kto czyta" jest spełniony dopiero wtedy, gdy ta kolumna
  jest prawdziwa**
- ✅ **SZÓSTY PUNKT, dopisany 2026-12-29 po przeglądzie: cztery klucze mają domyślną w DWÓCH miejscach.**
  `StepTransportConfig`, `IngestionKafkaConfig` i `ValidateRowsService` czytają swoje klucze przez
  `@Value` **z własnym domyślnym w nawiasie** — `${vidulum.ingestion.step.transport:in-process}`,
  `:1`, `:1`, `:PT24H` — a katalog deklaruje swoje przez `@DefaultValue`. Jeśli się rozjadą, **katalog
  zacznie kłamać**, a `IngestionPropertiesDefaultsTest` tego nie wykryje, bo porównuje katalog ze
  **stałymi w kodzie**, nie z literałami w adnotacjach. To ten sam kształt, który K13 miało usunąć:
  jedna nastawa, dwa zapisy, nic ich nie wiąże
- ✅ **rozwiązane testem, nie przeniesieniem** — bo `ValidateRowsService` żyje w `ingestion-staging`, które
  katalogu **nie widzi** (zależy tylko od kontraktu conductora) i tak ma być. Nazwa property jest
  kontraktem tekstowym; test czyta adnotacje `@Value` przez refleksję i porównuje ich domyślne z
  katalogiem. Stoi w `vidulum-ingestion-tests`, bo tylko ten moduł widzi całą rodzinę — ta sama
  przesłanka, co przy regułach ArchUnit. Łapie **dwa kształty**, bo rodzina używa dwóch: `@Value` na polu
  oraz stałą SpEL `SagaInstructionHandler.ACTIVE_ON_KAFKA` — czytanie samych adnotacji przegapiłoby tę
  drugą, a to **ona** niesie domyślną transportu, czyli klucza, za którego złą wartość repo już raz
  zapłaciło pętlą zwrotną po HTTP
- ✅ **asercja na LICZBĘ znalezisk, nie na niepustość.** Zacząłem od `isNotEmpty()`, ale to przechodzi tak
  samo, gdy skan przestanie cokolwiek znajdować — a wtedy brak znalezisk czyta się jak „rodzina przestała
  pisać domyślne w kodzie". Żąda teraz dokładnie czterech, wymienionych z nazwy
- ✅ **klucze wypisane w `application.yml`, wbrew temu, co najpierw argumentowałem.** Twierdziłem, że yml ma
  trzymać tylko to, co deployment **zmienia**, i podparłem to lekcją o `matchIfMissing` — a ta lekcja
  dotyczyła czego innego: brakującego property z groźną domyślną, nie tego, **gdzie** domyślne mają być
  widoczne. Repo mówi odwrotnie w liniach tuż nad tym blokiem: `valuation.currency: USD` ma komentarz
  „stated here rather than defaulted deep in a client". **Nastawa, której operator nie widzi, to nastawa,
  której nikt nie stroi**, a rekord w jarze nie jest miejscem, gdzie ktokolwiek zagląda
- ✅ **pięć niepodłączonych kluczy jest w ymlu listą ZAKOMENTOWANĄ**, nie aktywnymi wpisami — martwy klucz
  jako aktywny byłby gorszy od pominiętego: ktoś go ustawi i będzie wypatrywał efektu
- ✅ **trzecie miejsce wymagało trzeciego testu.** Te liczby żyją w `@DefaultValue`, inline w `@Value` i w
  ymlu. `IngestionYamlMatchesTheCatalogueTest` pilnuje trzeciej pary **porównaniem całych obiektów**, żeby
  klucz dodany do ymla i pominięty w asercji nie przeszedł. Sabotaż (`max-attempts: 7`) daje komunikat
  „one of the two is what the application does and the other is what every test asserts"
- ✅ **rekord ścięty z 17 pól do 7, bo dziesięć nic nie robiło.** Zmierzone po referencji do rekordu, nie
  po nazwie metody (pierwszy grep dał fałszywe trafienia na `AutonomyPolicy.maxQuestions()` i
  `ImportRows.progressEvery()`): **trzy** pola czyta `IngestionConductorConfig`, **cztery** deklarują
  domyślną porównywaną z inline `@Value`, a **dziesięć** — w tym cała grupa `policy` — nie miało
  czytelnika. Najgorszy przypadek: `@DefaultValue("50") int progressEvery` **wyglądał** jak konfiguracja,
  podczas gdy decydowała `SagaInstructions.DEFAULT_PROGRESS_EVERY = 50` tuż obok. Dwie liczby, jedna
  bezwładna
- **reguła zapisana w javadocu rekordu:** *zadeklarowane property, którego nikt nie czyta, nie jest
  dokumentacją — jest pokrętłem, które nic nie kręci.* Klucze, w które ta rodzina wrośnie, są nazwane w
  tabeli specyfikacji 04 wraz z zadaniem, które je urealni; nazwanie ich też w Javie byłoby obietnicą
  złożoną dwa razy i spełnioną raz
- ✅ **pełny reaktor zielony po obcięciu: 39 modułów, 2715 testów, 10:45.** Liczba ta sama co przed —
  zniknął jeden przypadek (porównanie progów `AutonomyPolicy` z katalogiem, razem z grupą `policy`) i
  doszedł jeden (`IngestionYamlMatchesTheCatalogueTest`)
- ✅ **jeden przypadek testowy ponad DoD:** AUTOPILOT różni się od `recommended()` **dokładnie jedną
  liczbą** (`maxQuestions`), co asertuje `usingRecursiveComparison().ignoringFields("level", "maxQuestions")`.
  To pilnuje, czym jest tryb: nie drugim zestawem progów, lecz tym samym z wyłączonymi pytaniami
- doszły dwa klucze w S12 (2026-12-20): `vidulum.ingestion.step.partitions` (domyślnie 1) i
  `vidulum.ingestion.step.replicas` (domyślnie 1), czytane przez `IngestionKafkaConfig`. Partycje są
  jedyne, bo klucz `sessionId` jest już na każdym rekordzie — podniesienie liczby nie przestawia
  kolejności w sesji. **Retencji topiców nadal nie ma** i to zostaje tutaj
- ✅ **ZROBIONE — `StepFailurePolicy` wyjęte z sagi**, 536 → 510 linii. **Czego NIE przeniosłem:**
  `carryOnWithoutTheModel` został w sadze. Martwy klasyfikator obchodzi się przez wysłanie RESOLVE
  przebieg 2, a **który krok jest następny, to kolejność procesu** — jedyny przedmiot tamtej klasy.
  Polityka odpowiada więc, **czy** krok jest obchodzony (`isWorkedAround`), a saga **czym**. Przeniesienie
  wysyłki wyglądałoby schludniej i postawiłoby granicę w złym miejscu
- **oryginalne brzmienie punktu:** przy okazji wyjąć `StepFailurePolicy` z sagi (cięcie C z analizy SOLID, Dziennik 2026-12-20):
  `afterFailure` + `retry` + `compensate` + `carryOnWithoutTheModel`, razem ze stałymi
  `DEFAULT_MAX_ATTEMPTS` i `ROLLBACK_WINDOW`. Tutaj, a nie wcześniej, bo **to zadanie i tak zmienia tym
  nastawom właściciela** — wyjmowanie ich osobno znaczy przenoszenie dwa razy. Granica jest ostra i
  mierzalna: ścieżka porażki czyta `maxAttempts` i nie wie nic o kolejności kroków, a ścieżka sukcesu
  **jest** kolejnością i nigdy nie patrzy na numer próby. `IngestionSaga` ma te dwie rzeczy rozdzielone
  już na warstwy 3 i 4, więc to przeniesienie, nie szukanie szwu. Precedens obok: `MaterialityFilter`
  wyszedł z tej samej klasy tym samym szwem

**Pliki:** `vidulum-app-ingestion/ingestion-conductor/`, `vidulum-app/src/main/resources/application.yml`
**Specyfikacja:** [04](ingestion-conductor-design/04-ingestion-conductor.md)

### K14 · Dopełnienie pól typów wyników kroków

**PR:** `feat(ingestion): pełne sygnatury StepOutcome`  
**Priorytet:** P0 · **Status:** **finished** · **Zależy od:** K7 · **Odblokowuje:** —

Pięć wyników kroków ma w specyfikacji tylko podpis w tabeli (CategoriesResolved, GroupsClassified, DecisionsLearned, ImportProgress, ImportCompensated). Dopóki pola nie są rozpisane, każdy worker wymyśla je sobie, a koperta StepReply jest wspólna.

**Definicja ukończenia:**
- każdy rekord StepOutcome ma wypisane pola i typy — dowiezione razem z K7/K8: wszystkie 13, w tym pięć, które miały w specyfikacji sam podpis
- test wyczerpujący po StepOutcome.getPermittedSubclasses() — `stepOutcomePermitsExactlyTheOutcomesOfDeclaredSteps` sprawdza zgodność w obie strony, wobec `StepOutcomes`

**Pliki:** `vidulum-app-ingestion/ingestion-conductor-api/`
**Specyfikacja:** [03](ingestion-conductor-design/03-ingestion-conductor-api.md)

### K15 · Money.plus i minus nie pilnują waluty

**PR:** `fix(shared-kernel): Money odmawia arytmetyki na różnych walutach`  
**Priorytet:** P1 · **Status:** **finished (2026-12-29)** · **Zależy od:** K9 · **Odblokowuje:** —

new Money(amount.add(other.amount), currency) — kwota z drugiej strony, waluta z tej. Zero kontroli, zero wyjątku. Dotyczy nie tylko ingestion: Money.plus liczy salda cash flow, wyceny portfela i pnl, więc każde zmieszanie walut jest dziś cichym błędem arytmetycznym. Zmiana w shared-kernelu, czyli pełny przebieg reaktora — do zrobienia razem z K9.

**ZROBIONE 2026-12-28.** Strażnik `sameCurrencyAs` na **czterech** metodach, nie dwóch.

**Definicja ukończenia:**
- ✅ **`plus`/`minus` rzucają, z komunikatem nazywającym obie waluty i obie kwoty** — kwoty dlatego, że
  komunikat trafia do logu, w którym trzeba rozpoznać miejsce wywołania
- ✅ **rozszerzone o `divide(Money)` i `diffPct`**, których zadanie nie wymieniało, a mają identyczny
  defekt: biorą kwotę drugiej strony i zachowują swoją walutę. Dla tych dwóch wynik jest w dodatku
  **proporcją**, więc waluta w zwracanym `Money` nigdy niczego nie znaczyła. Naprawienie dwóch z czterech
  drzwi byłoby gorsze niż nic, bo wyglądałoby na domknięte
- ✅ **`IllegalArgumentException`, nie `BusinessException` z `ErrorCode`** — i to jest decyzja, nie
  niedbalstwo. Wiersz w obcej walucie to porażka biznesowa i odpowiada na nią **M7**, wyżej. Dotarcie
  tutaj z dwiema walutami znaczy, że tamten strażnik był pominięty — czyli defekt w naszym kodzie, nie
  coś, co zrobił właściciel; odpowiedź 4xx kazałaby mu naprawiać coś, w czym nie ma udziału. Dlatego też
  **nic tego nie powinno łapać**. Precedens: Joda-Money robi to tak samo
- ✅ **`null` waluta przechodzi.** `Money` nie wymaga waluty przy konstrukcji, więc odmowa tutaj
  zamieniłaby jeden stary dokument w awarię — dokładnie ten tryb porażki, za który repo już raz
  zapłaciło, gdy zapisany IBAN re-walidowany przy każdym odczycie uczynił profil nieczytelnym
- ✅ **pięć testów, bo `Money` nie miał ANI JEDNEGO** — `vidulum-shared-kernel` zawierał testy
  `CostBasis`, `BusinessIdGenerator` i `JsonContent`, ale nie `Money`. To samo w sobie tłumaczy, jak
  defekt w najczęściej używanym typie wartości przetrwał do dziś
- ✅ **przegląd wywołań zrobiony przebiegiem, nie czytaniem.** 111 wywołań w produkcji — 44 w portfolio,
  5 risk, 4 trading, 3 pnl. Czytanie 111 miejsc jest mniej wiarygodne niż 2689 testów, więc przeglądem
  jest reaktor. Statycznie sprawdzone zostały tylko dwa miejsca, w których dwie waluty mogą się spotkać
  **z projektu**: `RiskManagementEngine:96` (suma ryzyka po aktywach) i `MakeTradeCommandHandler:66`
  (`value.plus(fee.totalFee())`, gdzie otwarty dokument `2026-10-13-fee-in-cost-basis.md` mówi wprost o
  **opłacie zapłaconej w trzecim aktywie**). Oba moduły przeszły: portfolio 208/208, trading 12/12
- ❌ **pełne `./mvnw clean test` — `BUILD FAILURE`, i to jest wartość tego zadania, nie jego porażka.**
  Jeden test padł: `TradingPortfolioIntegrationTest.shouldBuyBitcoinTest`, na żądaniu wyceny portfela w
  **EUR** — `cannot subtract 57000.0000 EUR and 57000.000 USD` w `PortfolioSummaryMapper:591`.
  **Odpowiedź na pytanie z DoD „czy któreś polegało na dzisiejszym zachowaniu" brzmi: tak, jedno.**
  Przedtem ta odejmowanie dawało liczbę z etykietą jednej waluty i wartością policzoną z dwóch,
  prezentowaną jako zysk pozycji
- **zdiagnozowane do przyczyny:** `changePrice(broker, origin, destination, amount, currency, pct)`
  rejestruje parę `origin/destination` z ceną oznaczoną przez `currency`. Wiersz 57 tego testu mówi
  `changePrice("BINANCE", "USD", "EUR", 0.95, "USD", 0)` — para **USD/EUR**, cena oznaczona **USD**. Cena
  pary X/Y musi być w Y: jeden dolar to `0,95 EUR`, nie `0,95 USD`. Sąsiedni wiersz 58 (`EUR/USD`,
  `1.05 USD`) jest poprawny, co pokazuje, że to literówka w jednym argumencie, a nie przyjęta konwencja
- ✅ **zbadane do końca, i moja hipoteza była błędna.** Podejrzewałem, że moduł kwotowań wyprowadza
  `BTC/EUR` i dziedziczy złą etykietę. **Nie — kod produkcyjny jest poprawny na całej długości:**
  `FxRate.convert` waliduje walutę wejścia i stempluje wynik walutą docelową, a `find` zwraca to, co
  opublikowano. Łańcuch `BTC/USD × USD→EUR` nawet się tu nie uruchomił, bo `USD/EUR` było w cache
- **prawdziwy przebieg zdarzeń:** portfel wpłaca 100 000 USD, kupuje BTC i zostaje z **60 000 USD
  gotówki**. Przy wycenie w euro gotówka jest zwykłym aktywem o tickerze `USD`, więc pytanie brzmi
  `USD/EUR` — i dostaje z cache cenę `0.95 USD`. Stąd `60000 × 0,95 = 57000` **USD** po stronie wartości,
  przy `57000 EUR` po stronie kosztu. Zgodność co do grosza po obu stronach wyklucza przypadek
- **dlaczego jedna strona wyszła dobrze, a druga źle — to jest ciekawsze niż sama literówka.**
  `denominateInCurrency` kończy się `Money.of(updatedAmount, currency.getId())`, czyli **wymusza**
  etykietę docelową niezależnie od tego, co mówi kwotowanie; druga ścieżka mnoży cenę wprost i dziedziczy
  jej etykietę. **Ta sama zła dana, dwa różne losy** — wymuszenie przepuściło ją niezauważoną
- ✅ **fixture poprawiony** (`"USD"` → `"EUR"` w jednym argumencie), z komentarzem wyjaśniającym, bo sam
  argument nie powie następnej osobie, dlaczego to miało znaczenie
- ✅ **pełne `./mvnw clean test` zielone: 39 modułów, 2694 testy, 10:35.**
  `TradingPortfolioIntegrationTest` 5/5 — ten sam, który padał
- **reguła wyniesiona z tego zadania:** status przestawiłem raz przedwcześnie, na podstawie „36/39 bez
  błędów", a awaria przyszła w module, którego jeszcze nie było widać. Jeden punkt DoD miał wtedy ⏳ i
  mimo to zadanie było odhaczone. **⏳ przy choćby jednym punkcie znaczy `open`** — a przy zmianie w
  shared-kernelu „prawie przeszło" nie znaczy nic, bo testy krzyżowe są na końcu kolejności

**ZNALEZISKO NA OSOBNE ZADANIE (rodzina `market`, nie ingestion): nic nie sprawdza, że kwotowanie pary
X/Y jest denominowane w Y.** `BrokerQuotationProvider.onPriceChange` przyjmuje etykietę publikującego na
wiarę — fixture opublikował `USD/EUR` z ceną „0.95 USD" i system to przyjął. Tuż obok, w tym samym
artefakcie, `FxRate.convert` **ma** tę walidację i rzuca. Poprawka fixture'u usuwa objaw, nie lukę; ta
luka jest tej samej klasy co K15, tylko warstwę dalej. Zadanie należy do `vidulum-quotation`, więc nie ma
go na tej tablicy — spisane osobno w
[`2026-12-29-quote-currency-validation.md`](2026-12-29-quote-currency-validation.md).
- **fałszywy alarm, warto wiedzieć:** `AggregatedPortfolio` sumuje po aktywach, ale to `Quantity.plus`,
  nie `Money.plus` — inny typ, nietknięty

**Pliki:** `vidulum-shared-kernel/src/main/java/com/multi/vidulum/common/Money.java`
**Specyfikacja:** [11](ingestion-conductor-design/11-znaleziska-z-danych.md)

### S1 · Encja sesji: jedna maszyna stanów z FAILED

**PR:** `feat(ingestion): sesja jako jedyny rekord procesu`  
**Priorytet:** P0 · **Status:** **finished** · **Zależy od:** K7 · **Odblokowuje:** S2, S4, T8, W6

IngestionSessionEntity z jedną fazą (nie trzema statusami), steps[], counters, groups[], decisions[], compensations i failure, które NIGDY nie jest zerowane. Plus repozytorium domenowe i DataCleaner.

**Definicja ukończenia:**
- @Version na encji
- test: fail → compensate → failure nadal obecne
- cleaner czyści przez remove(), nie dropCollection — zweryfikowane atrapą `MongoTemplate`: `remove` z pustym zapytaniem wołane, `dropCollection` **nigdy**
- ponad DoD, bo wyszło przy pisaniu: pierwsza porażka wygrywa (późniejsza nie przepisuje przyczyny), fazy końcowej nie da się opuścić, `expire()` odmawia na fazie końcowej, kompensacja dwa razy odmawia, a test strukturalny pilnuje, że encja ma **dokładnie jedno** pole enumowe — drugie byłoby drugim źródłem prawdy

**Pliki:** `vidulum-app-ingestion/ingestion-conductor/`
**Specyfikacja:** [04](ingestion-conductor-design/04-ingestion-conductor.md) §20.2

### S2 · IngestionSaga jako czysta funkcja

**PR:** `feat(ingestion): saga jako czysta funkcja decyzji o następnym kroku`  
**Priorytet:** P0 · **Status:** **finished** · **Zależy od:** K8, S1 · **Odblokowuje:** L4, S3, S6, S8, S13, W2

next(session, reply, now) → NextAction (Dispatch | Ask | Finish | Compensate | Fail | Ignore). Bez repozytorium, bez Kafki, bez zegara w polu — więc cała decyzyjność procesu jest testowalna tabelą.

**Definicja ukończenia:**
- 20 testów przejść — jest 26, plus parametryzowany
- test parametryzowany po IngestionPhase.values() × StepStatus.values() — rozszerzony o `IngestionStep.values()`, bo sama para (faza, status) nie wyznacza decyzji: decyduje **krok**, którego odpowiedź dotyczy. **672 kombinacje**, żadna nie zwraca null ani nie rzuca
- RESOLVE pomija CLASSIFY, gdy open jest puste — i to jest oszczędność, nie skrót: przy pustym `open` model **nie jest pytany ani razu**
- ponad DoD: `MaterialityFilter` musiał powstać tutaj, bo bez niego gałąź `Ask` nie ma czego zwrócić. Wyczerpująca tabela jego granic (89/90, 49/50, powód per grupa) zostaje w **S8**
- **rozdzielone 2026-12-20, 656 → 497 linii.** Pomiarem nie była wielkość pliku (47 % to dokumentacja),
  tylko **trzy wyczerpujące `switch` po `IngestionStep` w jednej klasie** — co dalej, jaki ładunek, czy
  da się odtworzyć z sesji. Dwa z trzech wyszły do `SagaInstructions`, przez co saga nie importuje już
  żadnego z dwunastu rekordów poleceń (48 → 28 importów); cztery projekcje sesji wróciły na
  `IngestionSessionEntity`, a wejście filtra do `policy/OpenGroupRecords`. Zostało to, co ma zostać:
  kolejność procesu w jednym switchu
- **czego świadomie nie zrobiono:** klasy per krok. `IngestionStep` to `enum`, są po nim cztery
  wyczerpujące switche w module i test iterujący `values()` — czternasty krok **ma** wysypać
  kompilację w czterech miejscach, a polimorfizm zamienia to na cztery po cichu niezarejestrowane
  klasy. Dodatkowo `forStep` rzuca dla VALIDATE, LEARN i PARSE, więc pod hierarchią byłby to
  *refused bequest* (Dziennik 2026-12-20)

**Pliki:** `vidulum-app-ingestion/ingestion-conductor/.../saga/`
**Specyfikacja:** [04](ingestion-conductor-design/04-ingestion-conductor.md) §A

### S3 · StepDispatcher in-process i przełącznik transportu

**PR:** `feat(ingestion): transport kroku wymienny, domyślnie in-process`  
**Priorytet:** P0 · **Status:** **finished** · **Zależy od:** S2 · **Odblokowuje:** S6, S12

vidulum.ingestion.step.transport = kafka | in-process, domyślnie in-process — bo matchIfMissing na implementacji zdalnej jest pułapką, którą ten projekt już raz przeżył. Testy komponentowe przechodzą całą sagę bez Dockera.

**Definicja ukończenia:**
- dwie implementacje, dokładnie jedna jako bean — sprawdzone `ApplicationContextRunner`-em na prawdziwym kontekście, nie refleksją po adnotacji (adnotacja niczego nie dowodzi: 28 adnotacji indeksu w tym repo nie tworzyło żadnego indeksu)
- domyślna jest lokalna — i `matchIfMissing` siedzi **na niej**, nigdy na zdalnej
- ponad DoD: nieznana wartość property zostawia aplikację **bez** dyspozytora zamiast po cichu wybrać jedną z dwóch; 12 poleceń ma 12 tras, a brak workera na classpathie kończy się głośnym wyjątkiem z nazwą kroku i sesji

**Pliki:** `vidulum-app-ingestion/ingestion-conductor/.../saga/`
**Specyfikacja:** [04](ingestion-conductor-design/04-ingestion-conductor.md)

### S4 · Start sesji: pre-flight, parsowanie, idempotencja po sha256

**PR:** `feat(ingestion): start sesji z pre-flightem cash flow i idempotencją pliku`  
**Priorytet:** P0 · **Status:** **finished** · **Zależy od:** K6, S1 · **Odblokowuje:** S5, S7, S17

exists + skeletonOf przed założeniem sesji (404/409 natychmiast), parsowanie przez intake, sha256 pliku jako klucz idempotencji startu, zapis sesji w fazie PARSED i wysłanie ValidateRows.

**Definicja ukończenia:**
- brak cash flow → 404, sesja nie powstaje — **ani jednego zapisu**, bo 404 zostawiające niedoszłą sesję jest gorsze niż samo 404
- ten sam plik dwa razy → ten sam sessionId, i sprawdzane **przed** strażnikiem jednej sesji: ponowne wgranie tego samego pliku to podwójne kliknięcie, nie konflikt
- ponad DoD: rekord kroku zapisywany **przed** wysłaniem polecenia, żeby awaria między jednym a drugim zostawiła krok bez odpowiedzi — wznawialny przez W3, zamiast zgubionego polecenia

**Pliki:** `vidulum-app-ingestion/ingestion-conductor/.../app/commands/`
**Specyfikacja:** [04](ingestion-conductor-design/04-ingestion-conductor.md) §D

### S5 · REST v2: start, widok sesji, lista

**PR:** `feat(ingestion): endpointy /api/v2/ingestion`  
**Priorytet:** P0 · **Status:** **finished** · **Zależy od:** S4 · **Odblokowuje:** S9, S11, S15, T11, U1, U2, W5

POST /api/v2/ingestion (202 + sessionId), GET /api/v2/ingestion/{id} z pełnym stanem procesu, GET /api/v2/ingestion?cashFlowId=. userId z JWT, sesja innego usera to 404 a nie 403.

**Definicja ukończenia:**
- jeden GET pokazuje fazy, kroki, czasy, liczniki, decyzje, odrzuty — plus grupy, politykę, kontrolę salda i `failure`, bo ekran porażki renderuje się z tej samej odpowiedzi
- 202 wraca przed wykonaniem pracy — asercja na fazie `PARSED` i na tym, że pierwsze polecenie jest wysłane, a nie zakończona
- ponad DoD: sesja innego usera to **404, nie 403** (403 potwierdziłoby, że istnieje), a lista cudzego cash flow jest po prostu pusta — lista nie jest zasobem, którego można komuś odmówić
- UWAGA: odrzuty per wiersz są dziś w `RowsValidated`, czyli w odpowiedzi kroku, a nie w widoku sesji. Wystawienie ich przez `GET /rows` to **S11**

**Pliki:** `vidulum-app-ingestion/ingestion-conductor/.../IngestionRestController.java`
**Specyfikacja:** [04](ingestion-conductor-design/04-ingestion-conductor.md)

### S6 · Odbiór odpowiedzi kroków i idempotencja

**PR:** `feat(ingestion): StepReplyListener i idempotentne księgowanie odpowiedzi`  
**Priorytet:** P0 · **Status:** **finished** · **Zależy od:** S2, S3 · **Odblokowuje:** S12, W1

Odpowiedź po instructionId zamyka krok; duplikat jest ignorowany, odpowiedź na nieaktualny stepId też, odpowiedź dla nieznanej sesji nie wywala konsumenta.

**Definicja ukończenia:**
- trzy testy ignorowania — nieznana sesja (konsument nie wywala się), duplikat, odpowiedź na nieaktualną próbę (po `stepId`, bo `instructionId` jest z założenia ten sam przy ponowieniu)
- historia kroków przeżywa ponowienia (trzy StepRecord, nie jeden)
- ponad DoD: księgowanie wyniku na sesji jako **wyczerpujący switch po `StepOutcome`**, więc czternasty wynik nie przejdzie bez decyzji, gdzie trafiają jego liczby; plus `SagaLoopClosesTest` — dowód, że pętla naprawdę się zamyka od pierwszego polecenia do `IMPORTED`

**Pliki:** `vidulum-app-ingestion/ingestion-conductor/.../saga/`
**Specyfikacja:** [04](ingestion-conductor-design/04-ingestion-conductor.md) §A

### S7 · Jedna aktywna sesja na cash flow w fazie SETUP

**PR:** `feat(ingestion): strażnik jednej aktywnej sesji na cash flow w SETUP`  
**Priorytet:** P0 · **Status:** **finished** · **Zależy od:** S4 · **Odblokowuje:** U1

rollbackImport kasuje cały import cash flow, nie wiersze jednej sesji — więc dwie sesje w SETUP znaczyłyby, że kompensacja jednej zabiera dane drugiej. Druga sesja dostaje 409, dopóki pierwsza nie jest w stanie końcowym.

**Definicja ukończenia:**
- 409 dla drugiej sesji
- po stanie końcowym pierwszej druga startuje

**Pliki:** `vidulum-app-ingestion/ingestion-conductor/.../app/commands/`
**Specyfikacja:** [10](ingestion-conductor-design/10-granice-artefaktow.md) §4 i główny §25

### S8 · AutonomyPolicy i filtr istotności

**PR:** `feat(ingestion): polityka autonomii i filtr istotności pytań`  
**Priorytet:** P1 · **Status:** `open` · **Zależy od:** S2 · **Odblokowuje:** S9, S16

Progi 90/50, pokrycie 90 procent wartości, maxQuestions 7, TTL decyzji, fallback i trzy poziomy: AUTOPILOT, REVIEW_MATERIAL, REVIEW_ALL. Polityka należy do conductora, bo to ona jest przedmiotem audytu w decisions[].

**Definicja ukończenia:**
- 8 kandydatów → 5 pytań i 3 IMMATERIAL
- granice 89/90 i 49/50 zamrożone testem
- każda nieprzepytana grupa ma zapisany powód
- ZMIERZONE w K12: na wyciągu kartowym 90 % wartości to 35 grup przy limicie 7 — limit wygrywa, a sesja raportuje, ile wartości naprawdę pokryły pytania
- **próg pewności 50 musi mieć co czytać.** ZMIERZONE 2026-12-20: `MaterialityFilter` czyta
  `group.suggestion()` w dwóch miejscach, a **`GroupRecord.suggestion` nie wypełnia nikt** — wszystkie
  trzy miejsca konstrukcji podają tam `null`, `resolvedWith` przepisuje to dalej, `absorb` ma
  `case GroupsClassified ignored -> { }`, a żaden test go nie ustawia. Dziś to nie defekt, tylko
  niedokończony szew: workerów jest 3 z 12, więc CLASSIFY nie ma kto obsłużyć. Skutek, gdy już będzie:
  `suggestion == null ? Integer.MAX_VALUE : confidence()` przepuszcza **każdą** grupę, więc próg 50
  nie odsiewa niczego, a cicha ścieżka „rozstrzygnij z podpowiedzi AI" (linia 131) nie wykonuje się
  nigdy. Do zamknięcia razem z **L1**: albo `GroupRecord` dostaje `suggestedWith(...)` i `absorb`
  przestaje ignorować `GroupsClassified`, albo filtr przestaje czytać pole, którego nie ma skąd wziąć
  — **jedno z dwóch, nie oba**

**Pliki:** `vidulum-app-ingestion/ingestion-conductor/.../policy/`
**Specyfikacja:** [04](ingestion-conductor-design/04-ingestion-conductor.md) §B

### S9 · Decyzje usera w jednym żądaniu

**PR:** `feat(ingestion): jedno żądanie na wszystkie decyzje sesji`  
**Priorytet:** P1 · **Status:** `open` · **Zależy od:** S5, S8 · **Odblokowuje:** R6, S10, T4, U4

POST /api/v2/ingestion/{id}/decisions przyjmuje odpowiedzi na wszystkie pytania naraz, zapisuje je w decisions[] z autorem i czasem, i zwraca NOWY stan sesji w tej samej odpowiedzi HTTP — żeby nie było okna, w którym ekran kłamie.

**Definicja ukończenia:**
- odpowiedź POST nie zawiera AWAITING_DECISION
- odpowiedź na zamkniętą decyzję odrzucona
- kategoria własna z CREATE_SUBCATEGORY trafia do planu

**Pliki:** `vidulum-app-ingestion/ingestion-conductor/.../app/commands/`
**Specyfikacja:** [04](ingestion-conductor-design/04-ingestion-conductor.md)

### S10 · TTL decyzji: polityka zamiast utraty uploadu

**PR:** `feat(ingestion): auto-rozstrzygnięcie decyzji po TTL`  
**Priorytet:** P1 · **Status:** `open` · **Zależy od:** S9 · **Odblokowuje:** U7

Nieodpowiedziana decyzja po 24 h dostaje recommended i zapis autoResolved=TTL, zamiast zabierać cały upload. Dziś TTL kasuje sesję i wiersze, więc trzeba powtórzyć od transformacji AI, czyli zapłacić modelowi drugi raz.

**Definicja ukończenia:**
- zegar przesunięty → rekomendacja zastosowana, import jedzie
- harmonogram nie rusza sesji w stanie końcowym

**Pliki:** `vidulum-app-ingestion/ingestion-conductor/.../saga/`
**Specyfikacja:** [04](ingestion-conductor-design/04-ingestion-conductor.md) §C

### S11 · Podgląd wierszy sesji przez staging-api

**PR:** `feat(ingestion): GET /api/v2/ingestion/{id}/rows`  
**Priorytet:** P1 · **Status:** `open` · **Zależy od:** M2, S5 · **Odblokowuje:** —

Podgląd wierszy z filtrem statusu, stronicowany, czytany przez IngestionRowsApi. Jedyna krawędź conductora do magazynu wierszy i jedyny powód jej istnienia; kontrakt nie ma metody zapisującej, więc nie może urosnąć w pisanie do cudzej kolekcji.

**Definicja ukończenia:**
- stronicowanie bez gubienia i dublowania wierszy
- conductor nie zależy od implementacji stagingu

**Pliki:** `vidulum-app-ingestion/ingestion-conductor/.../IngestionRestController.java`
**Specyfikacja:** [10](ingestion-conductor-design/10-granice-artefaktow.md) §4

### S12 · Kafka: topici poleceń, topic odpowiedzi, dispatcher

**PR:** `feat(ingestion): transport kafkowy sagi z kluczem sessionId`  
**Priorytet:** P0 · **Status:** **finished** · **Zależy od:** K8, S3, S6 · **Odblokowuje:** T1, T9, W4, Z4

Topic na krok plus jeden topic odpowiedzi, klucz sessionId dla kolejności per sesja, KafkaStepDispatcher i konfiguracja konsumentów z groupId nazwanym po module.

**Definicja ukończenia:**
- ~~ten sam przepływ przechodzi na obu transportach~~ → **przeniesione do T9**, bo dowód wymaga brokera,
  a moduł conductora nie ma Testcontainers. T9 ma to już w opisie; S12 dowozi kod obu transportów i
  dowodzi lokalnej połowy. Zależność jest w tę stronę, że T1 (moduł testów) czeka na S12, więc test
  nie mógł powstać wcześniej niż to, co testuje
- klucz = sessionId na każdym rekordzie — **sprawdzone dla wszystkich 12 kroków**
  (`KafkaStepDispatcherTest`), bo przy jednej partycji brak klucza niczego nie zmienia i wyszedłby
  dopiero przy jej podniesieniu, po cichu i tylko dla sesji, która trafi na rebalans
- ponad DoD: **13 topiców jako `KafkaAdmin.NewTopics`, nie `List<NewTopic>`** — ta druga nie jest przez
  `KafkaAdmin` zbierana, więc topici po prostu by nie powstały (broker ma
  `KAFKA_AUTO_CREATE_TOPICS_ENABLE: 'false'`), a pierwszym objawem byłby timeout producenta. Pierwsza
  wersja zwracała dokładnie tę listę; wyłapane czytaniem jara, nie testem na brokerze
- ponad DoD: **fabryki kontenerów deklaruje ten moduł, który subskrybuje** — staging swoją, writer dwie
  swoje. Nazwę daje gniazdo z kontraktu, konfigurację (typ na topicu, `groupId`, współbieżność) ten, kto
  czyta. Conductor trzymający je byłby tą jedyną krawędzią, dla której istnieje wiring przez
  `ObjectProvider`, i nie przeżyłby rozdzielenia workerów na obrazy
- ponad DoD: **`autoStartup` zamiast warunku na klasie listenera.** Gniazdo musi być beanem w **obu**
  transportach, bo dyspozytor in-process rozwiązuje je po typie — a `@ConditionalOnProperty` na
  listenerze zabrałby właśnie ten bean. Brak nazwanej fabryki wysypuje start niezależnie od tego, czy
  kontener wystartuje, więc fabryki są bezwarunkowe, a nie polluje się dzięki
  `SagaInstructionHandler.ACTIVE_ON_KAFKA`

**Pliki:** `vidulum-app-ingestion/ingestion-conductor/.../infrastructure/`
**Specyfikacja:** [projekt](2026-10-24-data-ingestion-conductor-saga.md) §10

### S13 · Tabela przejść sagi jako dokument, nie tylko nazwy testów

**PR:** `docs(ingestion): tabela przejść sagi (faza x status x polityka) do NextAction`  
**Priorytet:** P0 · **Status:** `open` · **Zależy od:** S2 · **Odblokowuje:** —

Najważniejsza klasa projektu jest dziś opisana wyłącznie dwudziestoma nazwami testów. Świeża sesja musi ją zrekonstruować z nazw, zamiast przeczytać. Tabela jest też wejściem dla testu parametryzowanego po IngestionPhase.values() x StepStatus.values().

**Definicja ukończenia:**
- tabela w specyfikacji 04, wiersz na kombinację
- test parametryzowany czyta te same kombinacje
- żadna kombinacja nie zwraca null

**Pliki:** `docs/features-backlog/ingestion-conductor-design/04-ingestion-conductor.md`
**Specyfikacja:** [04](ingestion-conductor-design/04-ingestion-conductor.md)

### S15 · Endpoint przerwania sesji

**PR:** `feat(ingestion): POST /{id}/abandon dla sesji przerwanej przez ownera`  
**Priorytet:** P1 · **Status:** `open` · **Zależy od:** S5 · **Odblokowuje:** U7

Faza ABANDONED jest w maszynie stanów od początku, ale nie ma endpointu, który by ją ustawiał — czyli przycisk Przerwij w UI nie ma czego zawołać. Wyszło przy rozpisaniu ekranów (specyfikacja 12).

**Definicja ukończenia:**
- dostępny w każdej fazie przed IMPORTING, później 409
- wiersze zostają do TTL, nie są kasowane od razu
- sesja przerwana jest czytelna przez GET, z powodem

**Pliki:** `vidulum-app-ingestion/ingestion-conductor/`
**Specyfikacja:** [12](ingestion-conductor-design/12-ui-flow.md)

### S16 · Jaki procent wartości pokryły zadane pytania

**PR:** `feat(ingestion): decisions[].valueCovered w widoku sesji`  
**Priorytet:** P1 · **Status:** `open` · **Zależy od:** S8 · **Odblokowuje:** U4

Na wyciągu przelewowym 4 pytania to 90 % wartości, na kartowym 7 pytań to znacznie mniej, bo 90 % wymagałoby 35. Bez tej liczby ekran decyzji sugeruje, że user rozstrzygnął wszystko, co istotne — a rozstrzygnął tyle, ile pozwolił limit.

**Definicja ukończenia:**
- pole w widoku sesji i w odpowiedzi POST /decisions
- liczone z tych samych udziałów, co filtr istotności
- UI pokazuje je zdaniem, nie procentem bez kontekstu

**Pliki:** `vidulum-app-ingestion/ingestion-conductor/`
**Specyfikacja:** [12](ingestion-conductor-design/12-ui-flow.md)

### S17 · Tryb sesji: backfill czy dowgranie

**PR:** `feat(ingestion): IngestionMode wyprowadzony z fazy cash flow`  
**Priorytet:** P1 · **Status:** `open` · **Zależy od:** S4 · **Odblokowuje:** S18, S20, U8, X8

Cały projekt opisuje backfill, a po atestacji cash flow jest OPEN i kolejne wyciągi wgrywa się w innym reżimie: duplikaty są normą, pytań zwykle nie ma, kompensacja nie działa, a domknięciem jest atestacja miesiąca. Tryb jest FAKTEM o cash flow, nie preferencją — SETUP daje BACKFILL, OPEN daje ONGOING, CLOSED odmowę.

**Definicja ukończenia:**
- tryb w sesji i w jej widoku, wyprowadzony przy starcie, nie wybierany
- polityka, dostępne akcje i domknięcie zależą od trybu
- test: ta sama sesja w SETUP i w OPEN daje różne zestawy akcji

**Pliki:** `vidulum-app-ingestion/ingestion-conductor/`
**Specyfikacja:** [13](ingestion-conductor-design/13-import-ciagly.md)

### S18 · Wyrównanie salda na koniec każdego wgrania

**PR:** `feat(ingestion): potwierdzenie salda po wgraniu i korekta wyrównująca`  
**Priorytet:** P1 · **Status:** `open` · **Zależy od:** S17, S19, S20, X9 · **Odblokowuje:** U9

Uogólnienie mechanizmu, który już istnieje dla importu historycznego: AttestHistoricalImportCommand ma createAdjustment, agregat tworzy cash change Balance Adjustment (CONFIRMED, Uncategorized, bankTransactionId=null), a projekcja dokłada go do miesiąca ACTIVE. Tutaj to samo, ale po KAŻDYM wgraniu — i to zastępuje atestację miesiąca jako mechanizm kontroli.

**Definicja ukończenia:**
- gdy wyciąg nosi saldo (kolumna z S19) — sprawdzenie automatyczne, bez pytania ownera
- gdy nie nosi — pytanie o saldo NA DZIEŃ OSTATNIEJ OPERACJI W PLIKU, nigdy o saldo dziś: inaczej korekta pochłania transakcje, które przyjdą w następnym pliku, i policzy je dwa razy
- korekta nazwana okresem, nie Balance Adjustment: Wyrównanie salda za XII 2025 – II 2026
- ekran różnicy pokazuje kandydatów na przyczynę: wiersze w obcej walucie, odrzucone, prowizoryczne
- działa dla ownera logującego się raz na kwartał: jedna korekta na wgranie, w miesiącu bieżącym
- WARUNEK (S20): przy wykrytej luce w danych wyrównanie jest ZABLOKOWANE — zmierzone, że pominięty wyciąg dałby korektę 1583,31 albo 2105,58 PLN, czyli cały brakujący miesiąc jako jedna transakcja zatwierdzona jednym kliknięciem

**Pliki:** `vidulum-app-ingestion/ingestion-conductor/`, `vidulum-app-cashflow/cashflow/`
**Specyfikacja:** [13](ingestion-conductor-design/13-import-ciagly.md)

### S19 · Osiemnasta kolumna: saldo po operacji

**PR:** `feat(ingestion): balanceAfter w formacie kanonicznym`  
**Priorytet:** P1 · **Status:** `open` · **Zależy od:** K5 · **Odblokowuje:** S18

Wyciąg Nest nosi kolumnę Saldo po operacji, a jej ostatnia wartość to 76 047,25 — dokładnie ta liczba, którą przewodnik manualnego testu każe przepisywać RĘCZNIE jako confirmedBalance. Transformacja ją wyrzuca: format kanoniczny ma 17 kolumn i żadna nie nosi salda. Pekao tej kolumny nie ma, więc pole jest opcjonalne.

**Definicja ukończenia:**
- kolumna opcjonalna, wypełniana gdy bank ją daje
- wymaga jednej zmiany w adapterze, który już dokleja trzy kolumny przy enrichmencie
- gdy wypełniona, kontrola salda nie wymaga ani jednego kliknięcia ownera
- fixture kanoniczny Nest dostaje tę kolumnę, Pekao zostaje bez niej — i test to pinuje
- UWAGA, do rozstrzygnięcia przy wzięciu zadania: **to jedyne zadanie tej tablicy, które narusza
  invariant „`bank-data-adapter` nietknięty"** (§16 dokumentu nadrzędnego). Adapter ma zabity na stałe
  adres v1, a tutaj dochodzi mu kolumna — decyzja świadoma, nie przeoczenie. Alternatywa (owner
  przepisuje saldo ręcznie przy każdym wgraniu) jest dokładnie tym, co S18 ma usunąć
- wymaga regeneracji fixture'u Nest przez `tools/fixtures/make_canonical_csv.py` i dociągnięcia
  `CanonicalFixtureMatchesRawStatementTest`; `CanonicalColumns.HEADERS` (K5) nosi już komentarz o tej
  osiemnastej kolumnie, więc miejsce jest wskazane

**Pliki:** `vidulum-app-ingestion/ingestion-canonical/`, `vidulum-cashflow-tests/src/test/resources/canonical/`
**Specyfikacja:** [13](ingestion-conductor-design/13-import-ciagly.md)

### S20 · Pokrycie danych: luki, nachodzenie, zapełnianie

**PR:** `feat(ingestion): pokrycie wyprowadzone z sesji, z lukami i ich uznawaniem`  
**Priorytet:** P1 · **Status:** `open` · **Zależy od:** S17 · **Odblokowuje:** S18, U10

Pokrycie jest twierdzeniem o tym, CO WGRANO, a nie o tym, jakie transakcje istnieją — i dlatego mieszka w conductorze, nie w stagingu. Pierwsza wersja (maksimum paidDate z alreadyImported) była za wąska: jedna data nie odróżnia miesiąca pustego od niewgranego i nie rozpoznaje pliku, który zapełnia znaną lukę. Czysta funkcja nad sesjami cash flow, bez nowej kolekcji.

**Definicja ukończenia:**
- Coverage(ranges, gaps) jako czysta funkcja nad sesjami IMPORTED i PARTIALLY_IMPORTED, skompensowane wypadają
- przedział z parametrów wgrania (owner wybrał zakres w bankowości), potem z metadanych wyciągu (Nest je ma, Pekao nie), na końcu z min/max wierszy jako DERIVED_FROM_ROWS
- miesiąc pokryty wyciągiem o ZERO wierszach jest pokryty, nie jest luką — tego wysoka woda nie umie
- granulacja DNI, nie miesięcy: przedziały stykające się dniem scalają się, a dziura 10-14 stycznia to pięć dni prawdziwych transakcji
- luka blokuje wyrównanie TYLKO gdy różnica salda jest niezerowa — przy zgodnym saldzie nie ma korekty do zablokowania, więc fałszywy alarm znika sam
- import wierszy nie jest blokowany w żadnym przypadku
- horyzont liczony od startPeriod: pierwszy wyciąg Pekao zaczyna się 11 stycznia przy startPeriod 2025-01, więc 10 dni jest luką i prosi o uznanie ACCOUNT_OPENED_LATER
- sesja skompensowana wypada z pokrycia i luka wraca
- uznanie luki jest trwałe i ma powód (konto otwarte później, bank nie wyeksportuje, brak transakcji) — system nie pyta o to samo dwa razy
- plik zapełniający lukę rozpoznany jako taki, nie jako plik starszy niż dane
- wysoka woda z alreadyImported zostaje jako kontrola krzyżowa: transakcje poza pokryciem weszły inną drogą i to jest stan legalny

**Pliki:** `vidulum-app-ingestion/ingestion-conductor/`
**Specyfikacja:** [13](ingestion-conductor-design/13-import-ciagly.md)

### M1 · Kontrakt magazynu wierszy, tylko do czytania

**PR:** `feat(ingestion): ingestion-staging-api jako kontrakt tylko do czytania`  
**Priorytet:** P0 · **Status:** **finished** · **Zależy od:** K7 · **Odblokowuje:** L1, M2, Z1

IngestionRowsApi: rowsOf, countsOf, rowsOfGroup plus StagedRowView i RowFilter. Trzech czytających (writer, klasyfikacja, conductor), zero piszących poza stagingiem — i kontrakt nie ma metody zapisującej, więc to nie jest obietnica, a kształt.

**Definicja ukończenia:**
- brak typu Mongo na powierzchni kontraktu — sprawdzane refleksyjnie po każdej metodzie, razem z asercją, że **żadna nie jest zapisem**: nazwa nie zaczyna się od save/delete/update/mark/apply, a żadna nie zwraca `void`
- ValidationStatus ma trzy stany, bez PENDING_MAPPING — pętla po `values()`
- LUKA do rozstrzygnięcia w U5: `RowFilter(statuses, resolved, imported)` z tej specyfikacji **nie wyraża listy „do przejrzenia"** (zaimportowane ORAZ prowizoryczne). Prowizoryczność jest własnością rozstrzygnięcia, nie tych trzech pól, więc da się ją odczytać per wiersz, ale nie stronicować

**Pliki:** `vidulum-app-ingestion/ingestion-staging-api/`
**Specyfikacja:** [05](ingestion-conductor-design/05-ingestion-staging.md)

### M2 · Encja wiersza, indeksy, TTL, cleaner

**PR:** `feat(ingestion): magazyn wierszy z indeksami i TTL`  
**Priorytet:** P0 · **Status:** **finished** · **Zależy od:** M1 · **Odblokowuje:** M3, M5, S11, T8, W6, Z2

IngestionRowEntity (original + validation + groupKey + resolution + importResult), dwa indeksy złożone, indeks TTL na expiresAt, repozytorium, implementacja kontraktu R i DataCleaner.

**Definicja ukończenia:**
- dokument na wiersz, nie tablica w sesji — i to jest cały powód, dla którego `cf_bank_txn_idx` w ogóle działa: Mongo dopuszcza powtórzenia wewnątrz tablicy jednego dokumentu
- cleaner czyści przez remove(), indeksy zostają — zweryfikowane atrapą `MongoTemplate`
- ponad DoD: `CanonicalRow` zapisywany **jako on sam**, bez przepisywania pola po polu do `OriginalDocument` — druga, ręczna kopia tego mapowania to dokładnie sposób, w jaki `bankTransactionId` raz wrócił ze storage'u jako null

**Pliki:** `vidulum-app-ingestion/ingestion-staging/`
**Specyfikacja:** [05](ingestion-conductor-design/05-ingestion-staging.md) §20.3

### M3 · Walidacja wiersza w jednej, zamrożonej kolejności

**PR:** `feat(ingestion): walidacja wierszy — duplikaty, okno importu, miesiące, przelewy własne`  
**Priorytet:** P0 · **Status:** **finished** · **Zależy od:** K8, M2 · **Odblokowuje:** M4, M6, M7, M8, M9, M14, T1, T5, U3

Duplikat po bankTransactionId, potem okno importu cashflow, i TYLKO jeśli przeszło — statusy miesięcy prognozy, żeby jedna zła data nie dała dwóch komunikatów. Plus wykrycie przelewu własnego po IBAN-ie i nadanie groupKey.

**Definicja ukończenia:**
- duplicateOfCashChangeId to id ISTNIEJĄCEGO cash change
- cztery pytania zewnętrzne na 402 wiersze, nie 1608 — wyszły **trzy**, bo czwarte (konta własne) przeniosło się do polecenia: `UserFinancialProfileApi.list()` jest per-wywołujący i worker w tle nie ma JWT. Test liczy wywołania i pilnuje, że liczba pytań nie rośnie z liczbą wierszy
- owner z polecenia, nie ze skeletonu — sprawdzane atrapą, która rzuca, gdyby ktoś sięgnął po `skeleton.owner()`
- ponad DoD: grupy liczone **tylko z wierszy ważnych**, bo duplikat już jest w cash flow, a odrzut nigdy nie wejdzie — liczenie ich ważyłoby pieniądze, których nie ma w grze, a to wejście filtra istotności

**Pliki:** `vidulum-app-ingestion/ingestion-staging/.../commands/`
**Specyfikacja:** [05](ingestion-conductor-design/05-ingestion-staging.md) §A–B

### M4 · Grupowanie wierszy i udział w wartości

**PR:** `feat(ingestion): grupy jako jednostka pracy pipeline'u`  
**Priorytet:** P0 · **Status:** **finished** · **Zależy od:** K11, M3 · **Odblokowuje:** M12, Z4

GroupSummary z licznikiem, sumą, trzema próbkami i valueShare — wejście filtra istotności. Wiersze auto-kategorizowalne grupują się po słowie klasyfikacji, nie po merchancie; kierunki są rozdzielone.

**Definicja ukończenia:**
- 402 wiersze → **22 grupy** na pliku złotym. Zadanie mówiło 38; **K12 zmierzyło 22 już w październiku** (Dziennik), licząc unikalne klucze przy generowaniu fixture'a, a M4 dostaje te same 22 **przepuszczając wyciąg przez kod produkcyjny** — dwie niezależne drogi do jednej liczby
- suma valueShare ≈ 1.0 — **spełnione** z tolerancją 1e-6, plus asercja, że każdy udział leży w (0,1]
- duplikaty i odrzuty poza sumami grup — **spełnione**, i sprawdzone od drugiej strony: ten sam wyciąg
  wgrany do cash flow, który już go ma, daje 402 duplikaty, zero ważnych wierszy i **zero grup** — nic
  nie jest na szali, więc nie ma o co pytać
- ponad DoD: **agregacja i próbki były już w kodzie** od S6; M4 to pomiar, który pokazał, że działają na
  prawdziwych danych. Doszły: suma `rowCount` po grupach równa liczbie ważnych wierszy (żaden wiersz w
  dwóch grupach ani w żadnej), klucze `CLASS|` bez duplikatów i zawsze dwuczłonowe, klucze `MERCHANT|`
  zawsze czteroczłonowe z kierunkiem na końcu zgodnym z `type()`
- ponad DoD: wyciągnięte wspólne atrapy — `CashFlowApiDouble` (siedem metod, których staging **nie
  wolno** wołać, odmawiających głośno) i `InMemoryIngestionRows` (pełne osiem metod kontraktu). Drugi
  komplet atrap w drugim pliku to ten kształt defektu, w którym jedna z nich odpowiada dalej po zmianie
  kontraktu — a przy pisaniu tego testu interfejs repozytorium trzy razy pod rząd miał metodę, której
  atrapa nie znała

**Pliki:** `vidulum-app-ingestion/ingestion-staging/.../commands/`
**Specyfikacja:** [05](ingestion-conductor-design/05-ingestion-staging.md) §C

### M5 · Zastosowanie rozstrzygnięcia, oznaczenie importu, kasowanie

**PR:** `feat(ingestion): trzy polecenia magazynu — apply, mark, discard`  
**Priorytet:** P0 · **Status:** **finished** · **Zależy od:** K8, M2 · **Odblokowuje:** W2, Z4

ApplyResolutionHandler przenosi rozstrzygnięcie grupy na jej wiersze jednym zapytaniem zbiorczym, MarkImportedHandler zapisuje pary rowId → cashChangeId, DiscardRowsHandler kasuje wiersze tylko swojej sesji.

**Definicja ukończenia:**
- 22 grupy → wiersze z resolution — **spełnione i zmierzone end-to-end w Z4: 402 z 402**
- wiersze innej sesji nietknięte — **spełnione**, osobny test na każdy z trzech kroków
- nieznany rowId pomijany bez wyjątku — **spełnione**; krok nadal kończy się sukcesem, bo w momencie
  MARK_IMPORTED pieniądze są już w cash flow i porażka kazałaby sadze kompensować udany import
- ponad DoD: wszystkie trzy kroki **idempotentne** — ponowienie po timeoucie niczego nie podwaja
- ponad DoD: `resolveWith` odmawia duplikatom i odrzutom (nie wchodzą, więc decyzja o nich byłaby
  decyzją o niczym), a `markImported` i `discard` są bezpieczne przy powtórzeniu

**Pliki:** `vidulum-app-ingestion/ingestion-staging/.../commands/`
**Specyfikacja:** [05](ingestion-conductor-design/05-ingestion-staging.md) §D

### M6 · Chunkowanie polecenia walidacji

**PR:** `feat(ingestion): dzielenie ValidateRows na części`  
**Priorytet:** P1 · **Status:** `open` · **Zależy od:** M3 · **Odblokowuje:** T9

Jedyne polecenie z danymi wierszowymi: 402 wiersze to ~160 KB i mieści się w domyślnym max.message.bytes, ale wyciąg 5000-wierszowy już nie. Chunki po 1000 wierszy, jedna odpowiedź po ostatnim.

**Definicja ukończenia:**
- trzy chunki → 402 dokumenty i jedna odpowiedź
- ponowienie chunka nie dubluje wierszy

**Pliki:** `vidulum-app-ingestion/ingestion-staging/.../commands/`
**Specyfikacja:** [projekt](2026-10-24-data-ingestion-conductor-saga.md) §19

### M7 · Waluta wiersza wobec waluty cash flow

**PR:** `feat(ingestion): odrzucenie wiersza w obcej walucie na etapie walidacji`  
**Priorytet:** P0 · **Status:** **finished (2026-12-28)** · **Zależy od:** K9, M3, X7 · **Odblokowuje:** —

Pekao ma 2 wiersze EUR w 789 PLN, a cash flow jest jednowalutowy. Money.plus bierze kwotę drugiej strony i SWOJĄ walutę bez żadnej kontroli, a ścieżka importu w cashflow nie patrzy na walutę ani razu — więc 22,14 EUR wchodzi jako 22,14 PLN i wychodzi dopiero jako CASHFLOW_BALANCE_MISMATCH przy atestacji, bez wyjaśnienia.

**ZROBIONE 2026-12-28.** Krok **0** w `RowValidator.judge` — przed wszystkimi pozostałymi, bo waluta jest
jedynym pytaniem, na które odpowiada sam wiersz; trzy kolejne kroki konsultują to, co cash flow już
zawiera.

**Piąty raz tego samego wzorca: blokada bez klucza.** X7 dodał do `CashFlowSkeletonView` **dwie** metody
dla **dwóch** zadań — `isSameAccount` dla M8 i `refusalFor(Money)` dla M7. M8 podłączyło pierwszą dzień
wcześniej; druga do dziś nie miała **ani jednego wołającego w produkcji** (wszystkie wywołania
`refusalFor` w repo to `ImportWindow.refusalFor(date, now)`, czyli kontrola daty). Javadoc `RowValidator`
wymieniał oba gniazda z nazwy: *„currency the cash flow does not hold - are tasks M8 and M7"*.

**Definicja ukończenia:**
- ✅ wiersz w obcej walucie → `REJECTED`, reszta wyciągu wchodzi normalnie
- ⚠️ **kod błędu to `CASHFLOW_CURRENCY_MISMATCH`, nie `INGESTION_CURRENCY_MISMATCH`** — świadome
  odstępstwo od brzmienia zadania. `refusalFor(Money)` zwraca gotowy `CurrencyMismatchException`, który
  **już niesie kod producenta**; wymyślenie własnego kodu po stronie ingestion to dokładnie ten błąd,
  który repo ma spisany: „konsument wymyślił nazwę dla cudzej porażki, więc ErrorCode, który producent już
  miał, nigdy do nikogo nie dociera". Tak samo działają odmowy okna importu
- UWAGA: waluta cash flow jest dziś NIEOSIĄGALNA przez kontrakt — CashFlowSkeletonView ma 7 pól i nie ma wśród nich ani rachunku, ani waluty; dlatego to zadanie zależy od X7
- ✅ komunikat nazywa obie waluty — niesie go wyjątek cashflow, nie ingestion
- ✅ **test na fixture Pekao: dokładnie 2 wiersze odrzucone** (`CLAUDE.AI SUBSCRIPTION` 22,14 i
  `ETSY.COM` 12,18 — zmierzone, 789 PLN i 2 EUR na 791 wierszy). Test asertuje **liczbę i walutę**
  odrzuconych, a komunikat porażki wypisuje id i walutę każdego, co zarobiło na siebie od razu: pierwszy
  przebieg dał 14 odrzuceń i od razu było widać, że 12 jest w PLN
- **pułapka, którą ten test odsłonił:** `activePeriod` musi stać **poza** ostatnim miesiącem wyciągu. W
  SETUP okno przyjmuje tylko miesiące historyczne, a te 12 wierszy ze stycznia 2026 było odrzucanych za
  bycie miesiącem bieżącym — poprawne zachowanie, ale liczba w teście znaczyłaby wtedy dwie rzeczy naraz
- ✅ **kolejność względem duplikatów zamrożona testem:** wiersz w obcej walucie nie może nigdy tu należeć,
  więc nie jest kandydatem na cokolwiek — także na duplikat. Odpowiedź „już zaimportowany" kazałaby
  właścicielowi nic nie robić z wierszem, który nigdy nie powinien był wejść

**Przy okazji zwinięty konstruktor `RowValidator`:** `ImportWindow` + `OwnedAccounts thisCashFlowsAccount`
+ `boolean cashFlowIsOpen` → jeden `CashFlowSkeletonView`. Sześć parametrów zeszło do czterech, a trzy
plasterki jednego obiektu przestały móc się rozjechać. To nie jest ozdobnik: M7 potrzebował **czwartego**
kawałka tego samego skeletonu, więc albo zwinięcie, albo doklejanie.

**Pliki:** `vidulum-app-ingestion/ingestion-staging/`
**Specyfikacja:** [11](ingestion-conductor-design/11-znaleziska-z-danych.md)

### M8 · Wyciąg musi należeć do tego cash flow

**PR:** `feat(ingestion): walidacja rachunku wyciągu wobec rachunku cash flow`  
**Priorytet:** P0 · **Status:** **finished (2026-12-28)** · **Zależy od:** M3, X7 · **Odblokowuje:** —

Okresy obu wyciągów nachodzą się na cały 2025 rok, więc import Pekao do cash flow Nest przechodzi dziś po cichu: daty się zgadzają, kategorie powstają, 791 cash changes wchodzi, a błąd wychodzi dopiero przy atestacji salda. Rachunek właściciela jest w każdym wierszu (źródłowy dla wypłat, docelowy dla wpłat), więc da się to sprawdzić raz na sesję.

**ZROBIONE 2026-12-28.** `ValidateRowsService.whoseStatementThisIs(...)` rozstrzyga, o czyj rachunek
chodzi, a serwis pyta o to jako **pierwszą rzecz** — przed osądzeniem choćby jednego wiersza.

**Reguła nie dostała własnej klasy, i to była korekta w trakcie.** Najpierw powstał rekord
`StatementAccount(BankAccountId, int namedByRows, int rowsTotal)` w `policy/`. Przegląd obnażył dwie
rzeczy po kolei: liczniki miały **jednego czytelnika w produkcji** — napis w komunikacie odmowy, przy
regule bez żadnego progu — więc poszły; a bez nich został rekord o jednym polu, które samo jest typem
wartości, czyli opakowanie bez zawartości. Została metoda prywatna w jedynym module, który ją woła.

**Uzasadnienie wydzielenia, którego broniłem, nie wytrzymało pomiaru.** Twierdziłem, że osobna klasa
kupuje tanie testy jednostkowe zamiast drogich komponentowych. Nieprawda: `@BeforeEach`
`ValidateRowsComponentTest` **już istniał**, więc pięć nowych przypadków nie kosztowało setupu, a cały
moduł nadal chodzi poniżej sekundy. Realna strata jest jedna i drobna — komunikat porażki mówi „sesja
odrzucona" zamiast „wybrano ten rachunek". W zamian testy sprawdzają **skutek** (nic nie trafiło do
magazynu), a nie wartość zwróconą przez funkcję.

**To była blokada bez klucza.** `CashFlowSkeletonView.isSameAccount` powstało w X7 **wprost po to**, żeby
M8 było wykonalne — i do dziś jego jedynymi wołającymi były własny test oraz `OwnedAccounts`, które
odpowiada na inne pytanie (czy *kontrahent* jest kontem właściciela). Metoda istniała, nikt jej nie wołał,
a zielony test dowodził tylko, że działa.

**Reguła: większością, nie jednomyślnością — zmierzone.** Nest nazywa jeden rachunek we wszystkich 402
wierszach, ale **Pekao nazywa swój główny w 784 z 791**, a pozostałe siedem wskazuje dwa inne rachunki
(jeden zapisany gołym NRB). Reguła „każdy wiersz musi się zgadzać" odrzuciłaby prawdziwy wyciąg, a „weź
pierwszy wiersz" oddałaby werdykt temu, od którego końca bank wyeksportował. **Milczenie nie jest
niezgodnością:** wyciąg bez kolumn rachunku nie mówi nic o tym, czyj jest, więc `of` odpowiada pusto i
import przechodzi — kontrola salda zostaje jako wolniejszy strażnik.

**Definicja ukończenia:**
- ✅ wyciąg innego rachunku → cała sesja odrzucona **przed zapisem wierszy**, `StepReply.rejected`
  z `INGESTION_STATEMENT_ACCOUNT_MISMATCH` (422). `REJECTED`, nie `FAILED`: ponowienie nie sprawi, że plik
  zacznie należeć do tego cash flow, a saga kompensuje porażkę i kończy odmowę
- ✅ komunikat podaje **oba** numery plus ile wierszy stało za twierdzeniem — bo tylko właściciel wie,
  który z dwóch jest pomyłką
- ✅ test: fixture Pekao do cash flow Nest = odmowa (`IngestionValidationTest`)
- ✅ **„przed zapisem wierszy" dowiedzione dopiero testem komponentowym** — i to była realna luka, znaleziona
  po pytaniu „czy mamy to pokryte testami?". Test integracyjny **nie umie** tego sprawdzić: widzi padniętą
  sesję z właściwym kodem, ale do magazynu wierszy nie zajrzy, bo czytanie ich przez HTTP to **S11**. Zostaje
  mu licznik, który i tak byłby zerowy — asercja bliska pustej. `ValidateRowsComponentTest` ma repozytorium
  w pamięci, więc może je po prostu zapytać: dwa nowe przypadki (odmowa z pustym `repository.rows`, oraz
  przeciwny — wyciąg nazywający rachunek tego cash flow przechodzi i zapisuje 10 wierszy)
- ✅ **sprawdzone sabotażem:** wyłączenie strażnika (`if (false && ...)`) wywala **trzy** testy naraz —
  odmowę z pustym magazynem, większość po stronie obcego rachunku i kierunek kolumn
- **uwaga na przyszłość:** wszystkie 11 wcześniejszych przypadków `ValidateRowsComponentTest` przechodziło
  gałęzią „milczenie nie jest niezgodnością", bo ich wiersze mają `null` w obu kolumnach rachunku — ścieżki
  odmowy nie dotykały wcale. **Zielony komplet testów komponentowych nie znaczy, że nowa gałąź jest pokryta**

**ZNALEZISKO, naprawione przy okazji: prowizje bankowe były klasyfikowane jako przelewy własne.**
`CanonicalRow.counterpartyAccount()` cofa się do przeciwnej kolumny, gdy semantyczna jest pusta — celowo,
bo AI czasem zapisuje rachunek nie tam. Ale **31 wierszy fixture'u Nest nie ma kontrahenta w ogóle, 30 z
nich to prowizje**, więc dla nich cofnięcie oddaje **własny rachunek właściciela**. Gdy ten rachunek jest
w profilu — a po M8 musi zgadzać się z cash flow — każda prowizja stawała się przelewem między własnymi
kontami i **wypadała z wydatków**. Prognoza zaniżałaby koszty banku po cichu.

Defekt był utajony, bo test używał IBAN-u nieobecnego w pliku i cofnięcie nigdy nie trafiało. **M8 go
uruchomiło, wymuszając zgodność rachunków.** Naprawa: `RowValidator` dostaje rachunek *tego* cash flow i
wyklucza go — przy podmianie kolumn w źródle stoi **inny** rachunek właściciela, przy prowizji **ten sam**,
i to jest jedyne, co te dwa przypadki rozróżnia. Dowodem jest `GoldenFileGroupingTest`: liczba grup spadła
z 22 na 21, zanim to naprawiłem.

**ZNALEZISKO: javadoc `FIXTURE_IBAN` kłamał.** Twierdził „IBAN, do którego należą kanoniczne fixture'y", a
ta stała była numerem **niewystępującym w żadnym z nich**. Zastąpiona przez `NEST_IBAN` i `PEKAO_IBAN`, z
liczbami wierszy. Dopóki nic nie porównywało rachunków, nieprawda w javadocu nie miała jak wyjść.

**ZOSTAJE OTWARTE: v1 nadal wpuszcza cudzy wyciąg.** `bank-data-ingestion` nie ma tej walidacji i jej nie
dostał — zadanie celowo obejmuje `ingestion-staging`, a v1 ginie w X4. Ale **v1 jest dziś ścieżką
produkcyjną**, więc dziura, którą M8 opisuje, jest tam nadal otwarta aż do X4. Świadoma decyzja o zakresie,
nie przeoczenie.

**Pliki:** `vidulum-app-ingestion/ingestion-staging/`
**Specyfikacja:** [11](ingestion-conductor-design/11-znaleziska-z-danych.md)

### M9 · Która data rządzi miesiącem transakcji

**PR:** `feat(ingestion): wybór daty decydującej o miesiącu, z regułą dla miesiąca zaatestowanego`  
**Priorytet:** P2 · **Status:** `open` · **Zależy od:** M3 · **Odblokowuje:** —

W Pekao operationDate różni się od bookingDate w 292 z 791 wierszy, a w 24 te daty są w RÓŻNYCH miesiącach (operacja 2025-12-31, księgowanie 2026-01-07). W Nest taki wiersz jest jeden, dlatego problem nie wyszedł wcześniej. Projekt nigdy tego nie wybrał, a wybór przesuwa 24 transakcje między miesiącami — i decyduje, czy wpadną w miesiąc read-only.

**Definicja ukończenia:**
- reguła zapisana: operationDate rządzi, bookingDate zostaje jako dana
- wyjątek: gdy miesiąc operacji jest ATTESTED a miesiąc księgowania otwarty, wiersz idzie do miesiąca księgowania z zapisanym powodem
- test na 24 wierszach Pekao przechodzących granicę miesiąca
- w trybie ciągłym (specyfikacja 13 §5) to ŚCIEŻKA GŁÓWNA, nie przypadek brzegowy: każdy wyciąg z początku miesiąca nosi operacje poprzedniego, zaksięgowane po jego zamknięciu
- argument arytmetyczny, nie wygoda: bez wyjątku dla miesiąca zaatestowanego dwa wiersze 21,99 PLN z wyciągu Pekao albo przepadają, albo psują już potwierdzone saldo grudnia

**Pliki:** `vidulum-app-ingestion/ingestion-staging/`
**Specyfikacja:** [11](ingestion-conductor-design/11-znaleziska-z-danych.md)

### M12 · Autoryzacja, storno i rozliczenie to jedna płatność

**PR:** `feat(ingestion): zwijanie trójek kartowych przed grupowaniem`  
**Priorytet:** P1 · **Status:** `open` · **Zależy od:** M4 · **Odblokowuje:** —

Zmierzone na wyciągu Pekao: 492 autoryzacje kartą, 43 rozliczenia i 45 storn, przy czym KAŻDE rozliczenie ma storno o identycznej kwocie. Netto wychodzi poprawnie, ale grupowanie tego nie wie: storno ma w tytule tylko numer karty i datę, więc trafia do innej grupy niż obciążenie. Skutek: BADOO pokazuje 94 wiersze i 2067 PLN, gdy zakupów było ~52 — a to valueShare napędza filtr istotności i ranking pytań.

**Definicja ukończenia:**
- parowanie po (karta, kwota, data) przed policzeniem grup
- suma i licznik grupy liczone po zwinięciu; owner widzi tyle transakcji, ile zrobił zakupów
- wiersze zwinięte zostają w magazynie i nadal wchodzą do cash flow — zwijamy GRUPOWANIE, nie dane
- test na fixture Pekao: 43 pary rozliczenie/storno rozpoznane, 2 storna bez pary zostają osobno
- **rozstrzygnąć, co liczy `counters.resolved()`** (ZMIERZONE 2026-12-27, Z4): to pole znaczy **grupy**
  po kroku RESOLVE i **wiersze** po APPLY_RESOLUTION — dwa znaczenia w jednym polu, pisane przez dwa
  różne ramiona `absorb()`. Wyszło, gdy test end-to-end asertował „22 grupy rozstrzygnięte" i dostał
  402. Tutaj, bo to zadanie i tak przelicza liczniki grup po zwinięciu par, więc dotyka tego samego
  miejsca. Albo dwa pola o jednoznacznych nazwach, albo jedno z udokumentowanym znaczeniem — byle nie
  to, co jest teraz: ekran, który renderuje „rozstrzygnięto N", pokazuje raz grupy, raz wiersze

**Pliki:** `vidulum-app-ingestion/ingestion-staging/`
**Specyfikacja:** [11](ingestion-conductor-design/11-znaleziska-z-danych.md)

### M14 · Pusty kontrahent: opłata banku nie ma drugiej strony

**PR:** `feat(ingestion): łańcuch zapasowy dla wymaganej nazwy transakcji`  
**Priorytet:** P1 · **Status:** `open` · **Zależy od:** M3 · **Odblokowuje:** —

W surowym wyciągu Pekao 7 z 791 wierszy ma pustą kolumnę 'Nadawca / Odbiorca', i wszystkie siedem to opłaty własne banku (PROWIZJE AUT. x6, POBRANIE ZALEGŁEJ OPŁATY x1). Kontrahent jest pusty ZGODNIE Z PRAWDĄ, bo kontrahentem jest sam bank — więc każdy wyciąg z każdego banku będzie miał takie wiersze. Tymczasem name w formacie kanonicznym jest polem WYMAGANYM, a jednocześnie kluczem grupowania w klasyfikacji: pusta nazwa zebrałaby wszystkie opłaty w jedną grupę.

**Definicja ukończenia:**
- łańcuch kontrahent -> tytuł -> typ operacji, pierwszy niepusty wygrywa
- pomiar potwierdza wystarczalność: wszystkie 7 wierszy mają niepusty Tytułem, a fixture kanoniczny ma 0 pustych name na 791 wierszy
- trzeci element łańcucha zostaje mimo to, bo POBRANIE ZALEGŁEJ OPŁATY pokazuje tytuł będący kopią typu — istnieje bank, który zostawi oba puste
- to NIE to samo co rozliczenia kartowe (M12): tam kontrahent jest, tylko nieprawdziwy jako merchant; tu kontrahenta nie ma i nie powinno być. Wydobywanie kontra uzupełnianie — dwie reguły, łatwe do pomylenia w jednym if
- test na siedmiu wierszach opłat z fixture Pekao

**Pliki:** `vidulum-app-ingestion/ingestion-canonical/`
**Specyfikacja:** [11](ingestion-conductor-design/11-znaleziska-z-danych.md)

### Z1 · Tworzenie kategorii jako osobny, nieprzemilczany krok

**PR:** `feat(ingestion): provisioning kategorii z planu, rodzice przed dziećmi`  
**Priorytet:** P0 · **Status:** **finished** · **Zależy od:** K8, M1 · **Odblokowuje:** Z2, Z3

CategoryPlan wykonywany osobnym krokiem: rodzice przed dziećmi (bo apply(CategoryCreatedEvent) rzuca bez rodzica), CategoryAlreadyExists to existed a nie błąd, a każda inna porażka to StepReply(FAILED) i import się NIE ZACZYNA. Dziś catch(Exception) + processed++ udaje sukces.

**Definicja ukończenia:**
- porażka tworzenia nie wpuszcza importu — i **zero dalszych wywołań** `createCategory` po błędzie
- created[] zgodne z tym, co naprawdę powstało
- moduł nie ma -data-mongodb w pomie — z komentarzem mówiącym, że to zdanie o module, nie przeoczenie
- ponad DoD: kolejność planu sprawdzana **zanim** cokolwiek powstanie (`validated()`), więc zły plan kosztuje zero zamiast pół drzewa kategorii; `retryable` rozróżnia odmowę biznesową od zerwanego połączenia, bo pomyłka w którąkolwiek stronę kosztuje coś realnego

**Pliki:** `vidulum-app-ingestion/ingestion-cashflow-writer/`
**Specyfikacja:** [08](ingestion-conductor-design/08-ingestion-cashflow-writer.md) §A

### Z2 · Import wierszy do cash flow z postępem

**PR:** `feat(ingestion): import wierszy przez kontrakt cashflow, z postępem`  
**Priorytet:** P0 · **Status:** **finished** · **Zależy od:** M2, Z1 · **Odblokowuje:** T1, U5, W5, Z4

Wiersze czytane stronicowo przez staging-api, HistoricalCashChange z nietkniętą skalą Money i strefą paidDate, dueDate = paidDate, bankTransactionId i flaga selfTransfer. Postęp jako StepReply(PARTIAL) co 50 wierszy — telemetria, która wreszcie ma konsumenta.

**Definicja ukończenia:**
- 402 wiersze → 402 wywołania i 402 pary
- ponowienie oddaje te same id (idempotencja po bankTransactionId)
- wiersz, który padł, nie zatrzymuje pozostałych — ale **odmowa całego importu tak**: `CASHFLOW_CLOSED` kończy krok jako `REJECTED` bez 402 prób przeciwko cash flow, który odmówił pierwszej
- ponad DoD: skala `Money`, strefa `paidDate`, `dueDate == paidDate` i `bankTransactionId` zamrożone osobnymi testami; postęp co 50 wierszy jako `PARTIAL`, monotonicznie rosnący

**Pliki:** `vidulum-app-ingestion/ingestion-cashflow-writer/`
**Specyfikacja:** [08](ingestion-conductor-design/08-ingestion-cashflow-writer.md) §B

### Z3 · Wycofanie importu z prawdziwymi liczbami

**PR:** `feat(ingestion): kompensacja importu po stronie cash flow`  
**Priorytet:** P1 · **Status:** `open` · **Zależy od:** Z1 · **Odblokowuje:** W2

Sprawdzenie isInSetup przed czymkolwiek (po atestacji odmowa z powodem ATTESTED), rollbackImport z deleteCategories wyprowadzonym z listy utworzonych, i raport z RollbackResult — bez zer z palca.

**Definicja ukończenia:**
- skeleton OPEN → REJECTED, zero wywołań
- liczby z RollbackResult, nie wymyślone

**Pliki:** `vidulum-app-ingestion/ingestion-cashflow-writer/`
**Specyfikacja:** [08](ingestion-conductor-design/08-ingestion-cashflow-writer.md) §C

### Z4 · Pierwszy import end-to-end bez pytań (AUTOPILOT)

**PR:** `feat(ingestion): 402 wiersze wchodzą bez jednej decyzji usera`  
**Priorytet:** P0 · **Status:** **finished** · **Zależy od:** M4, M5, S12, Z2 · **Odblokowuje:** T3

Zszycie fazy P1: start → walidacja → grupowanie → plan z fallbackiem → provisioning → import, wszystko poza wątkiem HTTP. Dowód, że szkielet działa, zanim dojdzie klasyfikacja i decyzje.

**Definicja ukończenia:**
- jedno żądanie usera, faza IMPORTED — **spełnione**, `FirstImportEndToEndTest` na Kafce: 402 wiersze,
  22 grupy, każda z decyzją, zero pytań, CLASSIFY nigdy nie odpalone
- cash changes w cash flow — **spełnione**: liczba równa `counters.imported()`, czytana z widoku cash
  flow, nie z sesji
- **kategorie: są 4, nie 11** — i to jest liczba zmierzona, nie szacunek.
  `Opłaty i prowizje/OUTFLOW`, `Przelewy wychodzące/OUTFLOW`, `Przelewy przychodzące/INFLOW`,
  `Płatności kartą/OUTFLOW`, wszystkie **nazwane słowami banku**, zero `Uncategorized` z fallbacku.
  Fallback oparty na kategorii banku może dać tylko tyle kategorii, ile bank użył, a ten wyciąg używa
  czterech — jedenaście było szacunkiem z projektu, tak samo jak 38 grup okazało się 22. Jedenaście
  wymaga bogatszej drabinki (**R2**), nie innego fallbacku
- import nie jedzie w wątku żądania — **spełnione na Kafce**; in-process dispatch to wywołanie metody,
  więc tam cała saga wykonuje się wewnątrz POST-a i 202 nie jest prawdą (opisane w javadocu bazy)
- **zamknięte: `GroupRecord` niesie teraz to, czym grupa jest** — doszły `merchant`, `bankCategory`,
  `classificationWord` i `selfTransfer`, a `summaryOf` zniknęło na rzecz `GroupRecord.asSummary()`, bo
  mapowanie pisane gdzie indziej to lista argumentów, którą ktoś musi trzymać w kolejności — i tak
  właśnie cztery z nich stały się `null`. **Odrzucony wariant:** czytanie tych pól z klucza
  (`MERCHANT|merchant|bankCategory|TYPE`). `GroupKey` **sanityzuje** separator w komponencie właśnie po
  to, żeby nazwa kontrahenta nie podrobiła struktury klucza; parsowanie klucza z powrotem odwraca tę
  ochronę i dwaj kontrahenci różniący się tylko znakiem `|` czytaliby się jako jeden

**Pliki:** `—`
**Specyfikacja:** [projekt](2026-10-24-data-ingestion-conductor-saga.md) §21

### L1 · Worker klasyfikacji i mapowanie na kontrakt silnika

**PR:** `feat(ingestion): worker klasyfikacji pytający kontraktu F66`  
**Priorytet:** P1 · **Status:** `open` · **Zależy od:** K8, M1 · **Odblokowuje:** L2, L3, L4

ClassifyGroups nosi KLUCZE grup, a worker dociąga ich wiersze przez staging-api — bo CategorizationRequest bierze transakcje i silnik grupuje je sam. Mapowanie na TransactionToCategorize to jedenaście wartości zmierzonych z kodu silnika.

**Definicja ukończenia:**
- jedno wywołanie suggestFor na całą partię
- wiersze tylko grup otwartych
- moduł bez spring-ai i bez webmvc
- **rozstrzygnąć, dokąd trafia podpowiedź** (druga strona znaleziska z **S8**, ZMIERZONE 2026-12-20):
  dziś `absorb` ma `case GroupsClassified ignored -> { }`, `GroupRecord` nie ma `suggestedWith(...)`, a
  wszystkie trzy miejsca konstrukcji podają `suggestion = null` — więc `MaterialityFilter` czyta pole,
  którego nie wypełnia nikt, i próg pewności 50 nie odsiewa niczego. Podpowiedzi docierają dziś tylko
  do kroku RESOLVE, przez `suggestionsIn(reply)`. **Albo** ten worker kończy się zapisem podpowiedzi na
  grupie, **albo** S8 przestaje jej szukać — nie oba

**Pliki:** `vidulum-app-ingestion/ingestion-classification/`
**Specyfikacja:** [06](ingestion-conductor-design/06-ingestion-classification.md)

### L2 · Cache odpowiedzi modelu z czyszczeniem

**PR:** `feat(ingestion): cache odpowiedzi klasyfikatora na requestHash`  
**Priorytet:** P1 · **Status:** `open` · **Zależy od:** L1 · **Odblokowuje:** T8

Odpowiedź za pieniądze zapisana raz: ponowienie kroku po awarii nie płaci drugi raz. Hash z cashFlowId, kluczy grup, języka i drzewa kategorii. Koszt raportowany w odpowiedzi, nie zapisywany w sesji — lekcja F67.

**Definicja ukończenia:**
- drugie wykonanie tego samego polecenia nie dotyka kontraktu
- cleaner czyści cache, inaczej przebieg udaje determinizm

**Pliki:** `vidulum-app-ingestion/ingestion-classification/`
**Specyfikacja:** [06](ingestion-conductor-design/06-ingestion-classification.md)

### L3 · Odwzorowanie odpowiedzi silnika na grupy

**PR:** `feat(ingestion): odwzorowanie sugestii silnika na klucze grup`  
**Priorytet:** P1 · **Status:** `open` · **Zależy od:** K11, L1 · **Odblokowuje:** R4

ContextMapping po parze (pattern, bankCategory), AutoCategorizableSuggestion po słowie klasyfikacji, BankCategoryFallback dla grup o słabym merchancie. Bez zgadywania, bo silnik już odpowiada per grupa.

**Definicja ukończenia:**
- trzy testy odwzorowania, jeden na kształt odpowiedzi
- sugestia bez pasującej grupy jest raportowana, nie gubiona

**Pliki:** `vidulum-app-ingestion/ingestion-classification/`
**Specyfikacja:** [10](ingestion-conductor-design/10-granice-artefaktow.md) §4

### L4 · Porażka klasyfikacji nie zabiera importu

**PR:** `feat(ingestion): polityka porażki klasyfikacji`  
**Priorytet:** P1 · **Status:** `open` · **Zależy od:** L1, S2 · **Odblokowuje:** T6

Timeout i 429 to FAILED retryable z backoffem; limit kosztu to REJECTED bez ponawiania, bo ponawianie tylko spali budżet. Po wyczerpaniu prób krok jest POMIJANY, drabina jedzie bez sugestii, import nie jest tracony.

**Definicja ukończenia:**
- sesja mówi CLASSIFY: FAILED i mimo to kończy IMPORTED
- nic nie trafia do cache przy porażce

**Pliki:** `vidulum-app-ingestion/ingestion-classification/`
**Specyfikacja:** [06](ingestion-conductor-design/06-ingestion-classification.md) §B

### R1 · Moduł rozstrzygania i trwałe mapowania

**PR:** `feat(ingestion): mapowania kategorii jako własność jednego modułu`  
**Priorytet:** P1 · **Status:** **finished (2026-12-29)** · **Zależy od:** K7 · **Odblokowuje:** R2, R6, R7, T8

CategoryMapping z @Version, repozytorium, cleaner. Pom ma cashflow-api wyłącznie dla typów Type i CategoryName — ani jednego wywołania metody, bo drzewo kategorii przychodzi w poleceniu jako CategorySnapshot.

**ZROBIONE 2026-12-29.** Pełny reaktor: 39 modułów, 2726 testów. Moduł urósł z 9 do 20 testów.

**Definicja ukończenia:**
- ✅ `MappingId` (nośnik, bez walidacji wzorca — id mapowania nie ma znaczenia biznesowego ani formatu,
  od którego ktokolwiek zależy), `CategoryMapping`, kontrakt repozytorium, encja, adapter, cleaner
- ✅ **cleaner dopisany, `remove()` nie `dropCollection`** — i to nie jest przepisanie reguły: ta kolekcja
  ma **unikalny indeks złożony**, od którego zależy tożsamość mapowania, więc dropnięcie nie byłoby powolnym
  wyciekiem, tylko po cichu zduplikowanym mapowaniem
- ✅ **reguła „zero wywołań `CashFlowModuleApi`" BYŁA JUŻ ZROBIONA** — pokryły ją trzy reguły z **T2**.
  Punkt odhaczony bez pisania czegokolwiek

**Kolekcja `ingestion_category_mappings`, nie `category_mappings` — sprawdzone PRZED napisaniem encji.**
v1 ma klasę o tej samej prostej nazwie na tej drugiej kolekcji, z innym kształtem dokumentu. Współdzielenie
nazwy dałoby dwie generacje czytające swoje dokumenty nawzajem — defekt ujawniający się dopiero, gdy są dane.

**DWIE KOLIZJE NAZW BEANÓW Z v1, obie przewidziane przy T11 i obie realne dopiero teraz.** Przy T11
zapisałem, że spodziewam się takich kolizji i że **nie wystąpiły** — wystąpiły, gdy doszła nowa klasa:
- `CategoryMappingDataCleaner` → `ConflictingBeanDefinitionException`, kontekst nie wstaje. **Objaw głośny**
- `CategoryMappingMongoRepository` → **żadnego konfliktu**: Spring Data też wyprowadza nazwę beana z prostej
  nazwy interfejsu, więc moje po prostu **wyparło v1-owe**, a kontekst padł trzy klasy dalej, na
  `FinalizeImportJobCommandHandler` chcącym beana, który przestał istnieć. **Ta sama pomyłka z cichszym
  objawem** — gdybym naprawił tylko pierwszą, druga wyglądałaby na niezwiązaną regresję

Obie naprawione prefiksem `Ingestion`, który rodzina i tak stosuje (`IngestionSessionDataCleaner`,
`IngestionRowDataCleaner`); moje klasy złamały ten wzorzec i dlatego trafiły na v1. **Reguła: dopóki v1 żyje,
nowa klasa w rodzinie v2 nosi prefiks — prosta nazwa klasy jest przestrzenią nazw Springa, nie tylko Javy.**

**To jest repozytorium bez wołającego**, czyli formalnie ten sam kształt, który ta tablica każe usuwać.
Różnica: DoD R1 obejmuje wyłącznie persystencję, a konsumenci są wymienieni z numerami — **R2**
(`CategoryLadder`, pierwszy czytelnik), **R7** (`forget`, stąd pole `learnedFrom`), **T8** (przeżycie
restartu). Gdyby R2 nie istniało w planie, to by nie powstało.

**Trzeci cleaner rodziny**, dokładnie tam, gdzie T11 przewidział: *„liczba rośnie razem z L2 i R1, nie
tutaj"*. `BootstrapWiresEveryModuleTest` asertuje teraz trzy.

**Pliki:** `vidulum-app-ingestion/ingestion-category-resolution/`
**Specyfikacja:** [07](ingestion-conductor-design/07-ingestion-category-resolution.md)

### R2 · CategoryLadder: sześć priorytetów w jednej kopii

**PR:** `feat(ingestion): drabina rozstrzygania kategorii w jednym miejscu`  
**Priorytet:** P1 · **Status:** **finished (2026-12-30)** · **Zależy od:** K8, R1 · **Odblokowuje:** R3, R5, R9

Self-transfer, dopasowanie bezpośrednie, wzorzec wyuczony, mapowanie, słowo klasyfikacji, sugestia AI — w tej kolejności, raz. Dziś drabina stoi w dwóch kopiach (763 i 436 linii), które już się rozjechały co do priorytetów.

**Definicja ukończenia:**
- ✅ test parametryzowany po ResolutionSource.values(): każde źródło kiedyś wygrywa —
  `shouldLetEverySourceWinSomewhere`, z `USER` i `FALLBACK` wyłączonymi i **osobną asercją, że drabina
  nigdy ich nie wystawia** (`shouldNeverAnswerWithASourceThatIsNotItsToGive`); samo wykluczenie
  z parametrów powiedziałoby tylko, że ich nie testujemy
- ✅ grupa pasująca do wszystkiego rozstrzyga się najwyższym — `shouldSettleOnTheHighestRungWhenEverythingMatches`
- ✅ matchLearned raz na przebieg, nie per grupa — **strukturalnie**: drabina dostaje `PatternMatches`
  jako wartość i nie ma referencji do `TransactionCategorizationApi`, więc nie ma czym zawołać go per
  grupę. Miejsce wołania raz na przebieg powstaje w R3

**Pliki:** `vidulum-app-ingestion/ingestion-category-resolution/`
**Specyfikacja:** [07](ingestion-conductor-design/07-ingestion-category-resolution.md) §A

**Co powstało:** `CategoryLadder` (sześć szczebli w metodzie `settle`), `LadderResult`
(`resolved` + `open` + `plan`) i `Thresholds` w `ingestion-conductor-api` — 20 testów drabiny, 40 w module.

**Czego nie dowiodło dwadzieścia zielonych testów.** Kolejność szczebli to cała treść tego zadania,
więc sprawdziłem ją sabotażem: sześć przestawień sąsiadujących par, każde osobno, z przywróceniem
i `diff -q` na końcu. Pierwszy przebieg złapał **pięć z sześciu**:

| przestawienie | czy test padł |
|---|---|
| pattern ponad direct | **nie** — test przechodził z niewłaściwego powodu |
| mapping ponad pattern | tak |
| mapping ponad direct | tak |
| classification ponad mapping | tak |
| ai ponad classification | **nie** — żaden test nie trzymał obu naraz |
| direct ponad self | tak |

Oba przecieki są tej samej natury — **test, który przechodzi, bo przeciwnik nie wystartował**:

- `shouldPreferDirectOverPattern` kierował wzorzec na kategorię, której nie było w snapshocie, a
  szczebel wzorca sam odmawia nazwania kategorii nieistniejącej w cash flow. DIRECT wygrywał walkowerem,
  w dowolnej kolejności. Naprawa: obie kategorie w snapshocie, więc o wyniku decyduje wyłącznie kolejność.
- Szczebel AI strzela dopiero od przebiegu drugiego, a wszystkie testy słowa klasyfikacji szły w
  pierwszym — więc **żaden test nie miał jednocześnie słowa klasyfikacji i sugestii modelu**, a to jedyna
  sytuacja, w której ta para o czymkolwiek decyduje. Doszedł
  `shouldPreferTheClassificationWordOverAConfidentModel` (pass 2, confidence 99 → wygrywa CLASSIFICATION).

Po obu naprawach **sześć z sześciu** przestawień wywraca dokładnie jeden test.

**Defekt w artefakcie kontraktu, który wyszedł dopiero przy pierwszym wołającym.**
`CategorySnapshot.parentOf` obiecuje w javadoc „null when the category is top-level or unknown",
a rzucało `NullPointerException` właśnie dla pierwszego z tych przypadków: mapowało na rodzica
**przed** `findFirst`, a `findFirst` odmawia elementu `null`. Kolejność dwóch operacji strumienia to
cała naprawa — `.findFirst().map(CategoryEntry::parent)` zamiast odwrotnie, bo `Optional.map` zwraca
puste dla `null`. Przetrwało, bo metoda miała **jednego wołającego: test pytający o podkategorię**.
Udokumentowana ścieżka nie została nigdy przejechana, dopóki drabina nie stała się pierwszym
produkcyjnym wołającym. Dopisany `categorySnapshotAnswersNullForATopLevelParentRatherThanThrowing`,
sprawdzony sabotażem (cofnięcie kolejności → NPE w dokładnie tym teście).

**Uzupełnienie c1 (2027-01-01): szczebel klasyfikacji pyta kontrakt, nie własną mapę.** Wyszło
z pytania o zagraniczne konto. Drabina miała własną kopię mapowania słowo → kategoria, która
(a) nazywała **cztery słowa spoza słownictwa** — TAX, LOAN, INSURANCE, SALARY, **0 wierszy na 1193**
w obu fixture'ach — i gubiła trzy, które słownictwo ma (`CASH_WITHDRAWAL` to **15 prawdziwych
wierszy** Pekao); (b) była **trzecią kopią** mapowania, które kontrakt silnika już trzymał, w innym
języku. Jedna opłata bankowa dostałaby więc `Opłaty bankowe` starą ścieżką i `Bank fees` nową —
dwie kategorie dla jednego faktu, sumowane w prognozie osobno.

Mapa skasowana; szczebel woła `CategorizationSuggestions.AutoCategorizableSuggestion`, dostając przy
okazji rodzica (`Zarządzanie kontem`), o którym nie wiedział. W ten sam sposób ujednolicony
`SELF_TRANSFER_CATEGORY` — bo self-transfery to **141 z 1193** wierszy, najczęstsza decyzja obu
ścieżek. `SELF_TRANSFER` jest tu **świadomie odmawiany** mimo że kontrakt ma dla niego nazwę: szczebel
wyżej klucza na fladze liczonej z faktycznych kont właściciela, a adapter *mówiący* „przelew własny"
nie może tego przesądzać — gdy oba źródła się nie zgadzają, to kontrola kont jest tą, która sprawdziła.

Dowód, że to jedna kopia, a nie dwie zgodne: pierwszy sabotaż (podmiana nazwy w kontrakcie) **nic nie
wykrył**, bo asercja testu też bierze nazwę z kontraktu — obie strony ruszyły się razem. Dopiero
sabotaż kasujący `BANK_FEE` z kontraktu wywrócił **4 testy**, bo test jest sterowany
`TransactionClassification.values()`, nie mapą. **Sabotaż, który zmienia oba końce naraz, niczego nie
dowodzi.**

Język nazw wymyślanych został świadomie **poza** c1 i jest osobnym zadaniem **R11** — jego zmierzony
zakres to cały słownik produktu razem z promptami (52 asercje na literały, dwa buildery promptów,
czwarta kopia inline w `StageTransactionsCommandHandler`), a nie pięć stringów.

> **Metoda z jednym testem i bez wołającego jest przetestowana dla przypadku, o którym akurat pomyślał
> autor.** To ten sam wzorzec, co pięć razy wcześniej na tej tablicy — mechanizm napisany,
> przetestowany i niepodłączony — tyle że tu brak wołającego ukrył nie martwy kod, lecz **błąd w kodzie
> żywym i zielonym**.

### R3 · Przebieg pierwszy: darmowa drabina bez modelu

**PR:** `feat(ingestion): RESOLVE bez AI jako pierwszy przebieg`  
**Priorytet:** P1 · **Status:** `open` · **Zależy od:** R2 · **Odblokowuje:** R4

Pierwszy przebieg używa wyłącznie tego, co darmowe, i oddaje open[] — czyli model jest pytany tylko o to, czego drabina nie rozstrzygnęła. Dziś user woła /ai-categorize dla całej sesji, zawsze, nie wiedząc, czy model jest potrzebny.

**Definicja ukończenia:**
- pusta pamięć → N z **22** grup rozstrzygniętych na pliku złotym; liczbę rozstrzygniętych darmowo trzeba zmierzyć razem z drabinką (dawne „9 z 38" było szacunkiem na szacunku)
- sugestie w przebiegu 1 są ignorowane

**Pliki:** `vidulum-app-ingestion/ingestion-category-resolution/`
**Specyfikacja:** [07](ingestion-conductor-design/07-ingestion-category-resolution.md) §D

### R4 · Przebieg drugi z sugestiami i progami

**PR:** `feat(ingestion): RESOLVE z sugestiami i progami pewności`  
**Priorytet:** P1 · **Status:** `open` · **Zależy od:** L3, R3 · **Odblokowuje:** R8, T4

Pewność ≥ 90 przyjęta bez pytania, 50–90 kandydat na pytanie, poniżej 50 fallback z flagą provisional. Progi przychodzą z polityki conductora — drabina ich nie wymyśla.

**Definicja ukończenia:**
- granice 89/90 i 49/50 zamrożone
- 21 z 29 otwartych grup rozstrzygniętych na pliku złotym

**Pliki:** `vidulum-app-ingestion/ingestion-category-resolution/`
**Specyfikacja:** [07](ingestion-conductor-design/07-ingestion-category-resolution.md) §A

### R5 · Plan kategorii: rodzice przed dziećmi

**PR:** `feat(ingestion): CategoryPlan z walidacją kolejności`  
**Priorytet:** P1 · **Status:** `open` · **Zależy od:** R2 · **Odblokowuje:** R10

Kolejność listy JEST kontraktem, więc validated() rzuca, gdy dziecko stoi przed rodzicem. Brakujący rodzic dopisany, nawet gdy model proponował tylko dziecko; ta sama nazwa w dwóch kierunkach to dwie pozycje.

**Definicja ukończenia:**
- plan 11 pozycji na pliku złotym, zwalidowany
- 12 grup w jedną nową kategorię → jedna pozycja

**Pliki:** `vidulum-app-ingestion/ingestion-category-resolution/`
**Specyfikacja:** [07](ingestion-conductor-design/07-ingestion-category-resolution.md) §B

### R6 · Nauka z decyzji człowieka

**PR:** `feat(ingestion): LEARN — mapowanie i wzorzec z decyzji usera`  
**Priorytet:** P1 · **Status:** `open` · **Zależy od:** R1, S9 · **Odblokowuje:** R8

Odpowiedź z remember=true staje się mapowaniem ORAZ wzorcem (PatternSource.USER). Druga identyczna decyzja poprawia, nie duplikuje; ponowienie polecenia nie zapisuje dwa razy.

**Definicja ukończenia:**
- 5 decyzji → 5 mapowań i 5 wzorców
- remember=false nie zapisuje nic
- ids zwrócone do kompensacji

**Pliki:** `vidulum-app-ingestion/ingestion-category-resolution/`
**Specyfikacja:** [07](ingestion-conductor-design/07-ingestion-category-resolution.md) §C

### R7 · Zapominanie: pierwszy konsument forget

**PR:** `feat(ingestion): UNLEARN — kompensacja wiedzy wyuczonej`  
**Priorytet:** P2 · **Status:** `open` · **Zależy od:** R1 · **Odblokowuje:** W2

TransactionCategorizationApi.forget ma dziś ZERO wywołań produkcyjnych: metoda kontraktu bez konsumenta. Ten krok jest jej pierwszym — jeśli transakcje są wycofywane, wzorce z akceptacji człowieka są tą samą decyzją.

**Definicja ukończenia:**
- forget wołane raz, mapowania tylko tego cash flow
- wiedza innego cash flow nietknięta

**Pliki:** `vidulum-app-ingestion/ingestion-category-resolution/`
**Specyfikacja:** [10](ingestion-conductor-design/10-granice-artefaktow.md) §2

### R8 · Drugi upload tego samego banku nie pyta o nic

**PR:** `feat(ingestion): dowód, że nauka działa — drugi wyciąg bez pytań`  
**Priorytet:** P1 · **Status:** `open` · **Zależy od:** R4, R6 · **Odblokowuje:** —

Po pierwszym imporcie drugi plik tego samego banku rozstrzyga się na priorytetach 0–2 i saga nie wchodzi w AWAITING_DECISION. To jest ta część redukcji interakcji, której nie da się udowodnić jednym przebiegiem.

**Definicja ukończenia:**
- drugi upload: decisions puste, faza IMPORTED
- pierwszy upload nadal pyta o ≤7 grup

**Pliki:** `—`
**Specyfikacja:** [projekt](2026-10-24-data-ingestion-conductor-saga.md) §11

### R9 · Generyczne kategorie banku nie są dopasowaniem

**PR:** `feat(ingestion): lista kategorii generycznych pomijanych w priorytecie 0 drabiny`  
**Priorytet:** P1 · **Status:** `open` · **Zależy od:** R2 · **Odblokowuje:** —

265 z 791 wierszy Pekao ma kategorię Inne albo Bez kategorii. Priorytet 0 drabiny dopasowuje bankCategory bezpośrednio do kategorii użytkownika, więc gdy w cash flow istnieje kategoria Inne, 173 wiersze wpadają do kosza, mijając wzorce i AI. Kontrakt silnika już zna to pojęcie (BankCategoryFallback pomija generyczne), więc drabina musi się z nim zgadzać.

**Definicja ukończenia:**
- lista generycznych w jednym miejscu, z Inne, Bez kategorii, Uncategorized i pustą
- wiersz z kategorią generyczną przechodzi do wzorców i AI, nie do dopasowania bezpośredniego
- test: 265 wierszy Pekao nie rozstrzyga się priorytetem 0
- **lista obowiązuje oba miejsca, nie tylko drabinę** — patrz niżej

**Korekta zakresu (2026-12-30, z analizy R2).** Lista musi obowiązywać także
`FallbackCategoryResolver.categoryFor`, które dziś pożycza `bankCategory()` dosłownie, a jedynym
filtrem jest „niepuste". Inaczej domyka się pętla: **fallback zakłada kategorię-kosz, a drabina ją
potem utwierdza** — przy drugim imporcie szczebel 0 dopasowuje do niej bezpośrednio, z
`confidence 100` i źródłem DIRECT, mijając wzorce i model. Kosz wygląda wtedy na pewną decyzję.

**Lista jest związana z językiem i to jest jej granica.** Siedem słów (pięć polskich, dwa
angielskie) nie łapie niemieckiego „Sonstiges", hiszpańskiego „Otros" ani francuskiego „Divers" —
więc dla zagranicznego wyciągu pętla wyżej odpala mimo R9. Dopasowanie bezpośrednie kończy na
`findIgnoringCase`, czyli dopasowuje **tylko kategorię, którą cash flow już ma**, więc świeży cash
flow jest bezpieczny; groźny jest dopiero drugi import. Dwa wyjścia, oba poza R9: sygnał z adaptera
(„to jest generyczna kategoria banku" jako fakt w zamkniętym słowniku, nie słowo do zgadywania),
albo próg statystyczny (kategoria pokrywająca >N% wyciągu przy niskiej różnorodności merchantów jest
koszem niezależnie od języka). Pierwsze jest zgodne z zasadą „kontrakt tekstowy z zamkniętym
słownikiem, nie współdzielony typ"; drugie nie potrzebuje słownika wcale.

**Pliki:** `vidulum-app-ingestion/ingestion-category-resolution/`
**Specyfikacja:** [11](ingestion-conductor-design/11-znaleziska-z-danych.md)

### R10 · Próg tworzenia nowej kategorii dla ogona

**PR:** `feat(ingestion): minimalna liczba wierszy, żeby plan tworzył nową kategorię`  
**Priorytet:** P2 · **Status:** `open` · **Zależy od:** R5 · **Odblokowuje:** —

Plan kategorii dla Nest to 4 pozycje, dla Pekao 38 — z czego 11 dotyczy grup po jednej lub dwie transakcje (Obuwie, Hotele, Kary i mandaty). Jeden wyciąg kartowy zaśmieca drzewo kategorii na stałe, bo kategorie zostają po imporcie, nawet gdy import zostanie wycofany.

**Definicja ukończenia:**
- próg konfigurowalny, domyślnie 3 wiersze
- grupa poniżej progu idzie do rodzica albo do fallbacku, z zapisanym powodem
- test: plan Pekao schodzi z 38 do liczby zmierzonej po zastosowaniu progu

**Pliki:** `vidulum-app-ingestion/ingestion-category-resolution/`
**Specyfikacja:** [11](ingestion-conductor-design/11-znaleziska-z-danych.md)

### R11 · Jeden język nazw kategorii, razem z promptami

**PR:** `refactor(ingestion): jeden język nazw kategorii w całym produkcie`  
**Priorytet:** P2 · **Status:** `open` · **Zależy od:** — · **Odblokowuje:** —

Nazwy kategorii, które aplikacja **wymyśla**, są dziś w dwóch językach naraz: kontrakt silnika mówi
`Opłaty bankowe` / `Zarządzanie kontem`, a `FallbackCategoryResolver` mówi `Uncategorized`. Zadanie
c1 ujednoliciło **jedno** mapowanie (klasyfikacja + self-transfer biorą nazwę z kontraktu), ale to
był zabieg na duplikacji, nie na języku — i świadomie zostawił resztę.

**Dlaczego to osobne zadanie, a nie wtrącenie.** Zmierzone przy c1: sensowny zakres to nie pięć
stringów w kontrakcie, lecz cały słownik kategorii produktu **razem z promptami**. Tabele w
`EnrichmentPromptBuilder` i `AiCategorizationPromptBuilder` każą modelowi zwracać polskie nazwy
(`Rozrywka`, `Zakupy spożywcze`, `Przelewy przychodzące`), więc przepisanie samego kontraktu
rozjechałoby mapowanie z promptem. Do tego dochodzą **52 asercje na literały** w czterech plikach
testowych (`CashFlowForecastProcessorTest` 25, `SelfTransferDetectionIntegrationTest` 24,
`ImportRowsComponentTest` 2, `CashFlowMonthlyForecastTest` 1) oraz druga kopia hard-kodowana inline
w `StageTransactionsCommandHandler:299-300`.

**Czego to zadanie NIE załatwi, i to jest jego granica.** Jeden język nazw wymyślanych **nie daje
jednego języka w cash flow**. Dopasowanie bezpośrednie (szczebel 0 drabiny) i fallback **pożyczają
słowo banku dosłownie** — i tak ma być, bo tłumaczenie go byłoby wymyśleniem kategorii, której
wyciąg nie ma. Polski użytkownik zobaczy więc `Artykuły spożywcze` od banku obok nazw wymyślonych,
w którymkolwiek języku je wybierzemy. **Uzasadnienie „dwa języki w cash flow są gorsze niż jeden
niewłaściwy" jest fałszywe** i nie wolno go użyć do uzasadnienia tego zadania — mieszanka zostanie
tak czy inaczej. Prawdziwy powód jest węższy: **nazwy, które wymyślamy sami, mają być spójne między
sobą**, żeby ten sam fakt nie dostał dwóch kategorii.

**Definicja ukończenia:**
- jeden język nazw wymyślanych, wybrany świadomie i zapisany tu jako decyzja
- kontrakt, `FallbackCategoryResolver`, `CategoryLadder` i inline w `StageTransactionsCommandHandler`
  mówią tym samym językiem
- tabele kategorii w obu builderach promptów zgadzają się z mapowaniem
- test, który pada, gdy prompt zacznie zwracać nazwę spoza słownika — inaczej rozjazd jest cichy
- żadnej asercji na literał nazwy: testy biorą nazwę ze źródła, które ją definiuje

**Pliki:** `bank-data-ai-categorization-api`, `bank-data-adapter`, `bank-data-ingestion`,
`ingestion-category-resolution`
**Specyfikacja:** — (decyzja produktowa, nie ma specyfikacji)

### W1 · Ponowienia, backoff i rozróżnienie FAILED/REJECTED

**PR:** `feat(ingestion): polityka ponowień kroku`  
**Priorytet:** P2 · **Status:** `open` · **Zależy od:** S6 · **Odblokowuje:** W3

maxAttempts z wykładniczym backoffem; Failure.retryable decyduje, czy w ogóle ponawiać. REJECTED (cash flow CLOSED, miesiąc ATTESTED) nie jest ponawiane, bo ponawianie nie pomoże.

**Definicja ukończenia:**
- trzy próby, potem kompensacja
- REJECTED → zero ponowień w steps[]

**Pliki:** `vidulum-app-ingestion/ingestion-conductor/.../saga/`
**Specyfikacja:** [projekt](2026-10-24-data-ingestion-conductor-saga.md) §13

### W2 · Łańcuch kompensacji per faza

**PR:** `feat(ingestion): kompensacja nazwana per faza, nie jedna flaga`  
**Priorytet:** P2 · **Status:** `open` · **Zależy od:** M5, R7, S2, Z3 · **Odblokowuje:** T6, U6, X2

UNIMPORT → UNLEARN → DISCARD_ROWS, w tej kolejności, z odmową gdy cash flow wyszedł z SETUP. Kategorie kasowane tylko te utworzone przez tę sesję; Uncategorized nigdy; mapowania zostają, bo to wiedza o banku, nie o wyciągu.

**Definicja ukończenia:**
- kolejność zamrożona testem
- failure zostaje po kompensacji
- compensations zerowane PO potwierdzeniu

**Pliki:** `vidulum-app-ingestion/ingestion-conductor/.../saga/`
**Specyfikacja:** [projekt](2026-10-24-data-ingestion-conductor-saga.md) §13

### W3 · Odzysk po awarii: krok bez odpowiedzi

**PR:** `feat(ingestion): harmonogram wznawiania zawieszonych kroków`  
**Priorytet:** P2 · **Status:** `open` · **Zależy od:** W1 · **Odblokowuje:** T7

Sesje w stanie niekończowym, których bieżący krok nie dostał odpowiedzi w deadline, są wznawiane TYM SAMYM instructionId albo kończone porażką z kompensacją. Dziś crash JVM zostawia zadanie w PROCESSING na zawsze.

**Definicja ukończenia:**
- wznowienie nie dubluje cash changes
- po maxAttempts: FAILED + kompensacja

**Pliki:** `vidulum-app-ingestion/ingestion-conductor/.../saga/`
**Specyfikacja:** [projekt](2026-10-24-data-ingestion-conductor-saga.md) §13

### W4 · DLQ dla poleceń i odpowiedzi

**PR:** `feat(ingestion): dead letter topic dla wiadomości trujących`  
**Priorytet:** P2 · **Status:** `open` · **Zależy od:** S12 · **Odblokowuje:** X3

DefaultErrorHandler z DeadLetterPublishingRecoverer na topicach poleceń i odpowiedzi. Bez tego polecenie zgubione po dziewięciu próbach to dokładnie ten kształt defektu, który raz już cicho zabił projekcję prognozy, a każdy zapis był 2xx.

**Definicja ukończenia:**
- wiadomość nieparsowalna ląduje w .dlt, konsument nie pętli się
- sesja przechodzi w FAILED z przyczyną

**Pliki:** `vidulum-app-ingestion/ingestion-conductor/.../infrastructure/`
**Specyfikacja:** [projekt](2026-10-24-data-ingestion-conductor-saga.md) §14

### W5 · Częściowy import i raport odrzutów

**PR:** `feat(ingestion): PARTIALLY_IMPORTED z raportem, co nie weszło`  
**Priorytet:** P2 · **Status:** `open` · **Zależy od:** S5, Z2 · **Odblokowuje:** U6

Wiersze odrzucone i duplikaty nie blokują wyciągu, ale muszą być widoczne: liczniki, powód per wiersz, id kolidującego cash change. Dziś sesja mówi COMPLETED, tylko licznik jest mniejszy, i nic nie mówi UI, że 15 wierszy nie weszło.

**Definicja ukończenia:**
- failed>0 → PARTIALLY_IMPORTED
- GET sesji pokazuje rejected[] z ErrorCode i duplicates[] z id

**Pliki:** `vidulum-app-ingestion/ingestion-conductor/`
**Specyfikacja:** [projekt](2026-10-24-data-ingestion-conductor-saga.md) §14

### W6 · Retencja: dane znikają, rekord procesu zostaje

**PR:** `feat(ingestion): TTL wierszy, retencja sesji, przypisywany EXPIRED`  
**Priorytet:** P2 · **Status:** `open` · **Zależy od:** M2, S1 · **Odblokowuje:** —

Wiersze mają TTL 24 h, sesja żyje do okna audytu po stanie końcowym, a EXPIRED jest PRZYPISYWANY przez harmonogram, nie udawany przez TTL Mongo. Dziś jest odwrotnie: sesja ma TTL, a ImportJobEntity nie ma żadnego.

**Definicja ukończenia:**
- po TTL wierszy sesja nadal czytelna przez GET
- EXPIRED pojawia się w steps/fazie, nie przez zniknięcie dokumentu

**Pliki:** `vidulum-app-ingestion/ingestion-conductor/`, `vidulum-app-ingestion/ingestion-staging/`
**Specyfikacja:** [projekt](2026-10-24-data-ingestion-conductor-saga.md) §23

### T1 · Moduł testów integracyjnych i jego baza

**PR:** `test(ingestion): vidulum-ingestion-tests z bazą, aktorami i atrapą klasyfikatora`  
**Priorytet:** P0 · **Status:** **finished** · **Zależy od:** K12, M3, S12, Z2 · **Odblokowuje:** T2, T3, T4, T5, T6, T7, T8, T9, T10, T11, T12

Bez src/main, Testcontainers, własny IngestionTestApplication, trzech aktorów HTTP i deterministyczna atrapa TransactionCategorizationApi. Zegar na 2026-01-15, NIE na 2022-01-01 — bo plik testowy ma transakcje z 2023–2025, a ImportWindow odrzuca przyszłość, więc test przechodziłby nie testując niczego.

**Definicja ukończenia:**
- moduł nie ma src/main — **spełnione**, 10 plików Java i jeden yml, wszystko w `src/test`
- żaden test nie woła prawdziwego modelu — **mocniej niż DoD**: spring-ai nie jest na classpathie tego
  modułu w ogóle (`dependency:list | grep -c spring-ai` = 0), bo zależność idzie na **kontrakt**
  kategoryzacji, a implementację zastępuje `DeterministicCategorizationApi`. Skutek uboczny:
  `application-test.yml` z cashflow-tests **nie nadawał się do skopiowania** — wyklucza osiem
  autokonfiguracji spring-ai, a Boot wywraca się, gdy wykluczana klasa nie istnieje na classpathie
- kontenery współdzielone, pełny przebieg < 5 min — **11 s** przy jednej klasie testowej; współdzielenie
  jest statycznym inicjalizatorem, nie `@Container`, więc dwunasta klasa nie podniesie dwunastego Mongo.
  Realna granica 5 min będzie mierzalna dopiero przy T3–T12
- ponad DoD: baza jedzie na **transporcie kafkowym**, nie in-process — patrz dziennik, to nie jest
  wybór kosmetyczny
- ponad DoD: **`Endpoints`** — wszystkie URL-e aktorów w jednym pliku, zamiast literałów w trzech
  klasach. Kopia, nie import: ścieżki stoją na `@RequestMapping` w **trzech różnych artefaktach**, a dwa
  z nich (`/cash-flow`, `/cash-flow-forecast`) nie należą do tej rodziny — sięganie po nie importem
  dałoby zależność kompilacyjną od cudzego kontrolera dla jednego stringa. URL jest kontraktem
  tekstowym, jak nazwa topicu i nagłówek CSV, więc kopia po obu stronach **plus test**:
  `EndpointsStillExistTest` woła każdą ścieżkę i wywraca się na 404

**Pliki:** `vidulum-ingestion-tests/`
**Specyfikacja:** [09](ingestion-conductor-design/09-ingestion-tests.md)

### T2 · Reguły architektoniczne rodziny, zero zwolnień

**PR:** `test(ingestion): IngestionBoundariesArchTest — 13 reguł bez listy wyjątków`  
**Priorytet:** P0 · **Status:** **finished (2026-12-29)** · **Zależy od:** T1 · **Odblokowuje:** —

Conductor nie zależy od implementacji workera i nie zna AI, tylko writer pisze do cash flow, tylko staging pisze wiersze, klasyfikacja jest liściem, każdy @KafkaListener implementuje gniazdo, każde polecenie jest rekordem, brak cykli. Moduł jest nowy, więc nie ma długu do zmierzenia.

**Definicja ukończenia:**
- ✅ **pełny reaktor zielony: 39 modułów, 2705 testów, 14:51** — przyrost +11 to dokładnie liczba nowych
  testów w tym pliku (było 3, jest 14)
- ✅ **14 testów = 12 reguł + 2 dowody negatywne, zero zwolnień.** Osiem reguł dopisanych 2026-12-29 do
  pięciu wcześniejszych: conductor nie zależy od implementacji workera · nie zna AI · tylko staging pisze
  wiersze · klasyfikacja jest liściem · każdy `@KafkaListener` implementuje gniazdo · każde polecenie jest
  rekordem · brak cykli · plus trzy na poziomie wywołań
- ✅ **trzy reguły na poziomie wywołań metod — i to nie jest formalność.** **Moduł trzymający referencję
  do kompozytu `CashFlowModuleApi`** (jak v1) **spełnia każdą regułę typową, wołając przez nią cokolwiek
  zechce.** Reguła typowa mówi „nie nazywaj kontraktu zapisu"; ta mówi „nie wołaj jego metod, niezależnie
  od tego, skąd masz referencję". Obie są potrzebne: pierwsza pilnuje grafu zależności, druga zachowania
- **trzecia z nich napisana przez negację:** conductor nie może wołać **niczego poza `skeletonOf`**,
  zamiast listy zakazanych metod — żeby metoda dodana jutro była odrzucona **domyślnie**, a nie dozwolona,
  dopóki ktoś o tym teście nie pomyśli
- ✅ **dowód negatywny dla reguły liścia** — bo ta reguła przechodzi dziś z niewłaściwego powodu:
  `ingestion-classification` **nie ma ani jednej klasy**. Obok stoi więc test kierujący ten sam kształt
  reguły na `ingestion_canonical`, pakiet, od którego zależą wszyscy, i żądający, by **zgłosił
  naruszenia**. Cisza tam znaczyłaby, że mechanizm jest ślepy i zielona reguła nic nie mówi
- ✅ **drugi dowód negatywny, nieprzewidziany w zadaniu: reguła cykli.** Przeszłaby identycznie, gdyby
  wzorzec plastrów nie dopasował niczego. ArchUnit nie ma `notBeFreeOfCycles` do odwrócenia, więc kontrolą
  jest `notDependOnEachOther` na tym samym wzorcu — te moduły na pewno od siebie zależą, więc brak
  naruszeń oznaczałby brak plastrów
- ✅ **sabotaż na regułach, które mogły dopasować nic:** odwrócenie `onlyStagingWritesRows` dało 68
  naruszeń (nazwy klas się rozwiązują), a odwrócenie `nobodyButTheWriterCallsAWriteOnACashFlow` wykryło
  **oba** wywołania zapisu u writera (predykat wywołania metody działa)
- **pułapka narzędziowa warta zapamiętania:** `ArchPredicates.target` **nie istnieje** w ArchUnit 1.3.0 —
  jest `JavaCall.Predicates.target`. Ten jeden zły import **wyłączył przetwarzanie adnotacji**, więc Lombok
  przestał generować pola `log` i kompilator pokazał błędy w zupełnie niezwiązanym pliku. Objaw wyglądał
  na coś innego niż przyczyna
- reguła gniazd ma od 2026-12-20 precyzyjniejszy haczyk: `SagaInstructionHandler` (marker bez metod)
  zamiast gołego `ModuleEventHandler`, który nosi też gniazda tradingu. `StepReplyHandler` celowo go
  nie ma — reguła musi dopuszczać oba rodzaje gniazd, nie jeden
- miejsce i narzędzie gotowe od T1: `archunit-junit5` jest w pomie `vidulum-ingestion-tests`, a reguły
  mają tam stanąć, bo tylko ten moduł widzi całą rodzinę naraz
- ✅ **3 z 13 reguł stoją od 2026-12-28** — `IngestionBoundariesArchTest` powstał przy T13:
  „tylko writer pisze do cash flow", „tylko staging pyta o zaimportowane", „rodzina nie bierze
  kompozytu". Plik istnieje, więc pozostałe dziesięć dopisuje się do niego, nie tworzy od zera
- **dwie dalsze reguły stanęły poza tym plikiem, i to nie jest niedbalstwo** — granica kontraktu cash
  flow dotyczy też `recurring-rules`, którego `vidulum-ingestion-tests` **nie ma na classpathzie**.
  Poszły więc do `ModuleBoundariesArchTest` w `vidulum-app`, jedynym module widzącym wszystko:
  `recurringRulesDoesNotTakeTheWholeCashFlowContract` i
  `nobodyButTheWriterAndV1WritesAStatementIntoACashFlow` (szersza od odpowiednika w rodzinie, z jawnym
  zwolnieniem dla v1 do czasu X4). **Każda reguła ma w javadocu zapisane, czemu mieszka w tym module,
  a nie w drugim** — razem pięć reguł granicznych zamiast 47 odmów
- **potwierdzone empirycznie, czemu TU, a nie w `ModuleBoundariesArchTest`:** te trzy reguły napisano
  najpierw w `vidulum-app` i **przeszły jako puste** — bootstrap nie zależy od żadnego modułu rodziny
  conductora, więc reguła nie dopasowała ani jednej klasy. Wyłapał to `failOnEmptyShould` ArchUnita,
  nie przegląd kodu. **Każdą nową regułę tej rodziny trzeba sprawdzić sabotażem**, bo zielony test w
  złym module niczego nie dowodzi

**Pliki:** `vidulum-ingestion-tests/src/test/`
**Specyfikacja:** [projekt](2026-10-24-data-ingestion-conductor-saga.md) §15

### T3 · Przepływ udany: AUTOPILOT na 402 wierszach

**PR:** `test(ingestion): cały wyciąg wchodzi bez jednej decyzji usera`  
**Priorytet:** P0 · **Status:** **finished (2026-12-28)** · **Zależy od:** T1, Z4 · **Odblokowuje:** X1, X4

Faza IMPORTED, liczniki, zero decyzji, cash changes w cash flow, pozycje w prognozie, kategorie. Plus
licznik żądań: dokładnie jedno zmieniające stan.

**ZROBIONE 2026-12-28.** Większość stała już od Z4 (`FirstImportEndToEndTest`): faza, liczniki, zero
decyzji, 22 grupy, kategorie, zgodność liczby cash changes z `imported`, jedno żądanie. Brakowało
**prognozy** — w teście nie było o niej ani słowa, a to jedyna asercja dowodząca, że pieniądze trafiły
we **właściwe miesiące**, a nie tylko do cash flow. Import może przejść bezbłędnie i położyć wyciąg
miesiąc obok; dlatego kontrakt niesie `ZonedDateTime`, a nie `LocalDate`.

**Dwie liczby tego zadania były nieprawdziwe — zmierzone:**

| | tablica mówiła | jest |
|---|---|---|
| cash changes | 381 | **402** (402 unikalne `bankTransactionId`, zero duplikatów, zero odrzuceń) |
| kategorie | 11 | **4** — tyle słów użył bank, a fallback nie wymyśli więcej |
| miesiące | 36 | **36** ✅ (2023-01 … 2025-12) |

Ta sama liczba stała też w **T7** i w DoD **M3** — oba poprawione przy okazji. Tablica ostrzegała już
(sekcja „Poprawione od razu"), że liczby z tamtego przykładu są ilustracyjne, a nie zmierzone; mimo to w
prozie trzech zadań stały jak fakty i tak właśnie wchodzi się w asercję pod złą wartość.

**Definicja ukończenia:**
- ✅ asercje przez konstruktory, nie buildery — `MonthTotals` jest rekordem z własnym `equals`
  porównującym przez `compareTo`, bo `1234.50` i `1234.5` to te same pieniądze, a `BigDecimal.equals`
  się z tym nie zgadza
- ✅ **suma miesiąca z prognozy równa sumie wierszy tego miesiąca** — 36 miesięcy, oczekiwanie liczone
  z pliku, nie wypisane. Tabela 36 miesięcy w teście byłaby drugą kopią wyciągu, a kopia jest tym, co
  się dezaktualizuje — czego „11 kategorii" wyżej jest dowodem
- ✅ asercja pod `await()`, bo projekcja jest karmiona zdarzeniami i **spóźnia się za importem** —
  osiągnięcie fazy IMPORTED nie wystarcza
- ✅ **sprawdzone sabotażem:** doliczenie **jednego grosza** do jednego miesiąca wywala test (pełne okno
  137 s, bo warunek nigdy nie trafia). Bez tego zielony test z własnym `equals` nie byłby dowodem

**Pliki:** `vidulum-ingestion-tests/src/test/`
**Specyfikacja:** [09](ingestion-conductor-design/09-ingestion-tests.md) §A

### T4 · Przepływ z decyzjami: ≤7 pytań, jedno żądanie

**PR:** `test(ingestion): REVIEW_MATERIAL — jeden ekran, jedno żądanie, import`  
**Priorytet:** P1 · **Status:** `open` · **Zależy od:** R4, S9, T1 · **Odblokowuje:** X4

AWAITING_DECISION z nie więcej niż siedmioma pytaniami, jedno POST z pięcioma odpowiedziami (jedna tworzy podkategorię), potem IMPORTED i ta hierarchia JEST w cash flow.

**Definicja ukończenia:**
- openDecisions.size() <= 7
- kategoria własna z parentem w cash flow
- drugi upload tego samego banku: zero pytań

**Pliki:** `vidulum-ingestion-tests/src/test/`
**Specyfikacja:** [09](ingestion-conductor-design/09-ingestion-tests.md) §A

### T5 · Walidacja i odmowy na działającym serwerze

**PR:** `test(ingestion): odrzuty, duplikaty, miesiąc zaatestowany, kody HTTP`  
**Priorytet:** P1 · **Status:** **finished (2026-12-28)** — 6 z 8 scenariuszy; dwa nieosiągalne, powody niżej · **Zależy od:** M3, T1 · **Odblokowuje:** X4, X6

Wiersze przed startPeriod i z przyszłości odrzucone z ErrorCode, ten sam plik dwa razy to 402 duplikaty i zero nowych cash changes, miesiąc ATTESTED odrzuca swoje wiersze, nieznany cash flow to 404, sesja innego usera to 404 a nie 403.

**ZROBIONE 2026-12-28** — `IngestionValidationTest`, 6 testów. Rozdziela dwa rodzaje odmowy, bo to jest
cały przedmiot zadania: **wiersz** kosztuje swój wiersz (odrzucony, policzony, pozostałe wchodzą, faza
nadal `IMPORTED`), a **żądanie** kosztuje żądanie (sesja w ogóle nie powstaje, odpowiedź to status HTTP
i `ErrorCode`).

**Definicja ukończenia:**
- ✅ **odrzut nie daje PARTIALLY_IMPORTED** — 408 wierszy, 6 odrzuconych, 402 zaimportowane, faza
  `IMPORTED` i `failure == null`. Sześć wierszy do obejrzenia to nie zepsuta sesja
- ✅ **powód odrzutu dowiedziony różnicowo, bo inaczej się nie dało.** Per-wierszowe `ErrorCode` **nie są
  na widoku sesji** — żyją w odpowiedzi kroku i docierają do ekranu przez `GET /rows`, czyli **S11**
  (otwarte). Sama liczba „6" przeszłaby tak samo, gdyby te wiersze odrzucono za zły numer rachunku.
  Dlatego drugi test uruchamia ten sam plik na cash flow z `startPeriod` 2021-01: cztery wczesne wiersze
  wchodzą, dwa z przyszłości nadal nie (zegar stoi na 2026-01-15). Zmieniło się wyłącznie okno importu,
  więc nic innego nie tłumaczy różnicy
- ⚠️ **`duplicateOfCashChangeId` nie zostało sprawdzone** — to samo ograniczenie: pole jest per wiersz, a
  wierszy sesji nie da się dziś odczytać przez HTTP. **Do dopisania przy S11**, które to zadanie
  odblokowuje
- ✅ ten sam wyciąg wyeksportowany ponownie → `duplicate == 402`, `imported == 0`
- ✅ te same bajty pod inną nazwą pliku → **ta sama sesja**, jedna w Mongo
- ✅ druga równoległa sesja w SETUP → **409** `INGESTION_SESSION_ALREADY_ACTIVE`
- ✅ nieznany cash flow → **404** `CASHFLOW_NOT_FOUND`, sesja nie powstaje
- ✅ sesja innego usera → 404 zamiast 403: pokryte wcześniej przez `IngestionTestBaseWorksTest`

**Sprzeczność w specyfikacji 09 §B, rozstrzygnięta.** Dwa sąsiednie scenariusze przeczyły sobie: „ten sam
plik dwa razy → `duplicate == 402`" i „te same bajty → ta sama sesja". `findBySha256` **nie filtruje po
fazie**, więc identyczne bajty zawsze oddają pierwszą sesję i do sprawdzania duplikatów nigdy nie
dochodzi. Test duplikatów używa więc pliku o **tych samych transakcjach i innych bajtach** — wyciąg
wyeksportowany ponownie, wiersze w odwrotnej kolejności. To jest realne: banki eksportują od najnowszych
albo od najstarszych, zależnie od tego, gdzie się kliknie.

**Dwa scenariusze nieosiągalne, każdy z innego powodu — oba warte zadania:**
- ❌ `shouldRefuseClosedCashFlow` — **nic w kodzie produkcyjnym nie ustawia `CashFlowStatus.CLOSED`**.
  Strażnik jest (`skeleton.isClosed()` → `CASHFLOW_CLOSED`), ścieżki do tego stanu nie ma. Ten sam
  kształt co X8: blokada jest, klucza nikt nie przekręca
- ❌ `shouldRefuseImportIntoAttestedMonth` — `MakeMonthlyAttestationCommand` i handler istnieją, ale
  nadawcę mają **wyłącznie w trzech generatorach testowych**; endpointu nie ma, i to jest właśnie **X8**.
  Da się wysłać komendę przez `CommandGateway` wprost w teście, ale ten moduł z założenia rozmawia przez
  HTTP, więc to decyzja do podjęcia przy X8, nie obejście do wprowadzenia po cichu

**Przy okazji, wzorzec aktora:** pierwsza wersja testu budowała **drugą kopię żądania multipart**.
Ścieżka błędu wylądowała w `IngestionHttpActor.startExpectingError`, gdzie dzieli konstrukcję żądania ze
`start` — bo nazwa części i parametr `autonomyLevel` to dokładnie te szczegóły, które kopia przekręca.

**Pliki:** `vidulum-ingestion-tests/src/test/`
**Specyfikacja:** [09](ingestion-conductor-design/09-ingestion-tests.md) §B

### T6 · Porażki i kompensacja end-to-end

**PR:** `test(ingestion): klasyfikacja pada, provisioning pada, kompensacja po częściowym imporcie`  
**Priorytet:** P2 · **Status:** `open` · **Zależy od:** L4, T1, W2 · **Odblokowuje:** X4

Trzy scenariusze, trzy różne zachowania: klasyfikacja pada i import mimo to przechodzi, provisioning pada i NIC nie wchodzi, częściowy import kompensowany do pustego cash flow z zachowanym failure. Plus odmowa kompensacji po atestacji.

**Definicja ukończenia:**
- po kompensacji cash flow pusty, wzorce zapomniane, faza COMPENSATED
- failure nadal obecne

**Pliki:** `vidulum-ingestion-tests/src/test/`
**Specyfikacja:** [09](ingestion-conductor-design/09-ingestion-tests.md) §C

### T7 · Odzysk po zgubionej odpowiedzi

**PR:** `test(ingestion): wznowienie kroku dowodzi idempotencji end-to-end`  
**Priorytet:** P2 · **Status:** `open` · **Zależy od:** T1, W3 · **Odblokowuje:** —

Przełącznik testowy gubi StepReply z importu, harmonogram wznawia ten sam instructionId, a w cash flow jest dokładnie **402** cash changes, nie 804. (Liczba poprawiona 2026-12-28 z 381 — T3 zmierzył, że fixture Nest daje 402 wiersze bez odrzuceń i bez duplikatów.) To jedyny test, który dowodzi idempotencji na prawdziwym agregacie, a nie na atrapie.

**Definicja ukończenia:**
- dokładnie 402 cash changes po wznowieniu
- steps[] pokazuje dwie próby

**Pliki:** `vidulum-ingestion-tests/src/test/`
**Specyfikacja:** [09](ingestion-conductor-design/09-ingestion-tests.md) §C

### T8 · Storage: indeksy, wersje, cleanery

**PR:** `test(ingestion): indeksy w bazie, konflikt wersji, czyszczenie kolekcji`  
**Priorytet:** P1 · **Status:** `open` · **Zależy od:** L2, M2, R1, S1, T1 · **Odblokowuje:** —

Asercja na indexOps(...).getIndexInfo(), nie na adnotacji — bo adnotacja niczego nie dowodzi. Dwa równoległe POST decyzji: jeden 409. Cleanery czyszczą cztery kolekcje I indeksy zostają. Cache klasyfikatora nie przeżywa czyszczenia.

**Definicja ukończenia:**
- indeksy złożone i TTL obecne w bazie
- po czyszczeniu kolekcje puste, indeksy na miejscu
- po czyszczeniu klasyfikator wołany ponownie

**Pliki:** `vidulum-ingestion-tests/src/test/`
**Specyfikacja:** [09](ingestion-conductor-design/09-ingestion-tests.md) §D

### T9 · Kafka jako kontrakt i parytet transportów

**PR:** `test(ingestion): klucz partycji, chunkowanie, ten sam przepływ bez Kafki`  
**Priorytet:** P1 · **Status:** `open` · **Zależy od:** M6, S12, T1 · **Odblokowuje:** —

Każdy rekord kluczowany sessionId, polecenie walidacji dzielone dla wyciągu 5000-wierszowego, i ten sam przepływ przechodzi na transporcie in-process — to ten test pilnuje, że testy komponentowe modułów nie kłamią. Plus: brak topicu faktów, dopóki nie ma konsumenta.

**Definicja ukończenia:**
- klucz = sessionId na każdym rekordzie
- in-process i kafka dają ten sam stan końcowy

**Pliki:** `vidulum-ingestion-tests/src/test/`
**Specyfikacja:** [09](ingestion-conductor-design/09-ingestion-tests.md) §E

### T10 · Test słownika klasyfikacji wobec adaptera

**PR:** `test(ingestion): zgodność słownika klasyfikacji z bank-data-adapter`  
**Priorytet:** P1 · **Status:** `open` · **Zależy od:** K5, T1 · **Odblokowuje:** —

Kopia enuma po dwóch stronach granicy tekstowej jest celowa, ale rozjazd jest cichy. Ten test psuje się, gdy którakolwiek strona zyska słowo, którego nie ma druga — i jest jedynym powodem, dla którego moduł testów zależy od adaptera.

**Definicja ukończenia:**
- zbiory nazw stałych identyczne
- fromString nie zwraca UNKNOWN dla żadnego słowa adaptera

**Pliki:** `vidulum-ingestion-tests/src/test/`
**Specyfikacja:** [09](ingestion-conductor-design/09-ingestion-tests.md) §G

### T11 · Bootstrap: wiring, zależności, cleanery

**PR:** `feat(app): wpięcie rodziny ingestion do bootstrapu`  
**Priorytet:** P0 · **Status:** **finished (2026-12-29)** · **Zależy od:** S5, T1 · **Odblokowuje:** —

Sześć zależności compile w vidulum-app (bez nich moduły się zbudują, ale nie wstaną), asercje w BootstrapWiresEveryModuleTest i cztery nowe DataCleaner zbierane przez List<DataCleaner>. @SpringBootApplication skanuje com.multi.vidulum, więc pakiety ingestion_* znajdą się same — o ile są na classpathie.

**ZROBIONE 2026-12-29** (status po zielonym reaktorze — patrz ostatni punkt).

**Znalezisko, które to zadanie w istocie opisuje, zmierzone przed wzięciem go:** **żaden** z sześciu
modułów rodziny v2 nie był zależnością `vidulum-app`. Saga, staging, writer, rozstrzyganie, a także
strażnicy rachunku (**M8**) i waluty (**M7**) istniały wyłącznie na classpathzie
`vidulum-ingestion-tests`. **Pipeline był zbudowany, a aplikacja go nie zawierała** — przez cały czas,
gdy dokładaliśmy do niego kolejne zadania. `@SpringBootApplication` skanuje `com.multi.vidulum`, więc
pakiety `ingestion_*` znajdują się same, ale tylko jeśli są na classpathie.

**Definicja ukończenia:**
- ✅ **sześć zależności `compile` w `vidulum-app`**, z komentarzem mówiącym, co naprawiają — sam blok XML
  tego nie powie. Dwa z tych modułów (`canonical`, `intake`) celowo nie mają Springa i są potrzebne, bo
  konfiguracja conductora buduje ich klasy ręcznie
- ✅ kontroler v2 obecny w kontekście
- ~~cztery cleanery widoczne jako beany~~ → **dwa**, i to jest stan faktyczny, nie obniżenie poprzeczki
  (ZMIERZONE 2026-12-26): `IngestionSessionDataCleaner` w conductorze i `IngestionRowDataCleaner` w
  stagingu. Pozostałe dwa miały należeć do `ingestion-classification` i `ingestion-category-resolution`,
  a te nie mają jeszcze ani jednej klasy — więc liczba rośnie razem z **L2** i **R1**, nie tutaj
- **jedna pułapka już zdjęta przez T1:** brakowało beana `CanonicalCsvParser` (intake jest celowo bez
  Springa, więc parser nie ma adnotacji), co wywalało start kontekstu na `StartIngestionCommandHandler`.
  Powstał `IngestionConductorConfig`, więc T11 tego już nie odkryje — a odkryłoby, bo pierwszy prawdziwy
  kontekst nad tą rodziną padł dokładnie na to
- ✅ **plus `IngestionSaga` jako bean** — nie coś, co każdy test buduje sobie sam
- ✅ **dwa cleanery widoczne jako beany**, sprawdzone po nazwie klasy
- ✅ **nieużywany starter spring-ai usunięty** z `bank-data-ingestion`. Zapis mówił o **dwóch**, jest
  **jeden** — drugi zniknął wcześniej; zero importów `org.springframework.ai` w module. **Sprawdzone po
  usunięciu, czy kontekst nadal wstaje**, bo starter dostarcza beany przez autokonfigurację i brak
  importów go nie dowodzi. Wstaje
- **czego się spodziewałem, a nie wystąpiło:** kolizji beanów przy v1 i v2 naraz na classpathie — dwóch
  implementacji jednego kontraktu albo zduplikowanych nazw. Kontekst wstał za pierwszym razem, co jest
  argumentem za tym, że rozdział na `*-api` plus marker `ModuleApi` działa: obie generacje mówią do
  cashflow przez te same kontrakty i nie wchodzą sobie w drogę
- **dlaczego test na kompilację by tego nie wykrył** (zapisane przy asercjach): moduł nieobecny w
  aplikacji kompiluje się tak samo dobrze jak obecny. Pyta o to wyłącznie kontekst
- ✅ **pełny reaktor zielony: 39 modułów, 2694 testy, 12:12** — za drugim podejściem, patrz niżej

**PIERWSZY PRZEBIEG PADŁ, I TO JEST NAJWAŻNIEJSZY WYNIK TEGO ZADANIA.** `ModuleBoundariesArchTest`
zgłosił **9 naruszeń** dwóch reguł, które istnieją od dawna: osiem publicznych listenerów Kafki
(`StepReplyListener`, `ValidateRowsListener`, `ApplyResolutionListener`, `DiscardRowsListener`,
`MarkImportedListener`, `ImportRowsListener`, `ProvisionCategoriesListener`, `ResolveCategoriesListener`)
oraz publiczne `IngestionRowsApiImpl`.

**Ten dług narastał przez cały czas budowania v2 i nie miał jak wyjść**, bo ten test czyta
`com.multi.vidulum` **z classpathu `vidulum-app`**, na którym tej rodziny nie było. Czyli: rodzina rosła
**poza zasięgiem reguł, które miały jej pilnować**, a wpięcie do bootstrapu je uruchomiło. Dzień wcześniej
trafiłem na drugą stronę tej samej monety — własne reguły granicy przeszły tam jako puste i musiałem je
przenieść do `IngestionBoundariesArchTest`.

**Wskazówka dla T2:** dwie siatki widzą co innego i pytają o co innego. `IngestionBoundariesArchTest`
tych dziewięciu naruszeń **nie łapał** — ma reguły o granicach kontraktu cash flow, nie o widoczności
listenerów. Część z pozostałych ośmiu reguł trzeba będzie sprawdzić w obu miejscach.

- ✅ **naprawione: dziewięć klas straciło `public`.** Sprawdzone przed cięciem, nie po: żaden listener nie
  jest nigdzie nazwany po imieniu, a `IngestionRowsApiImpl` tylko przez własny test komponentowy, który
  leży w **tym samym pakiecie** — więc widoczność pakietowa wystarcza
- **drobiazg metodyczny:** ósmy listener (`ValidateRowsListener`) nie zmieścił się w pierwszym wycinku
  logu, który obejrzałem. Naprawa z pamięci zamiast z pełnej listy zostawiłaby jeden

**Pliki:** `vidulum-app/pom.xml`, `vidulum-app/src/test/java/com/multi/vidulum/BootstrapWiresEveryModuleTest.java`
**Specyfikacja:** [10](ingestion-conductor-design/10-granice-artefaktow.md) §8

### T12 · Zegar testowy rodziny: stały i przesuwalny

**PR:** `test(ingestion): FixedClockConfig i MutableClock dla modułu testów`  
**Priorytet:** P1 · **Status:** `open` · **Zależy od:** T1 · **Odblokowuje:** —

FixedClockConfig istnieje tylko w vidulum-cashflow-tests (inny artefakt), a MutableClock nie istnieje w repo wcale — a testy TTL decyzji, retencji i deadline kroku go wymagają. Zegar stały musi stać PO danych testowych (2026-01-15), nie na 2022-01-01, bo ImportWindow odrzuca przyszłość.

**Definicja ukończenia:**
- dwa beany: stały i przesuwalny, wybierane profilem testu
- advanceClockBy przesuwa też harmonogramy
- test: zegar przed danymi → wszystkie wiersze odrzucone (dowód, że data ma znaczenie)

**Pliki:** `vidulum-ingestion-tests/src/test/java/`
**Specyfikacja:** [09](ingestion-conductor-design/09-ingestion-tests.md)

### U1 · Ekran startu i trzy odmowy wejściowe

**PR:** `feat(ui): ekran startu importu z obsługą 404, 409 i 400`  
**Priorytet:** P1 · **Status:** `open` · **Zależy od:** S5, S7 · **Odblokowuje:** —

Jedno żądanie zmieniające stan zamiast dzisiejszych siedmiu. Trzy odmowy mają trzy różne wyjścia: 409 to LINK do trwającej sesji, niezgodny rachunek pokazuje oba numery, zły format nazywa brakującą kolumnę.

**Definicja ukończenia:**
- 409 renderowane jako link, nie jako błąd
- komunikat o rachunku pokazuje oba numery obok siebie
- po 202 UI przechodzi na ekran przetwarzania bez dodatkowego GET

**Pliki:** `frontend`
**Specyfikacja:** [12](ingestion-conductor-design/12-ui-flow.md)

### U2 · Warstwa pollingu i jedno źródło stanu

**PR:** `feat(ui): render fazy z GET sesji, bez stanu lokalnego`  
**Priorytet:** P1 · **Status:** `open` · **Zależy od:** S5 · **Odblokowuje:** U3, U4, U5, U6, U7

Każdy ekran jest funkcją phase z odpowiedzi. UI nie wyprowadza fazy, nie trzyma jej u siebie i nie zgaduje, co dalej — bo faza zmienia się też bez udziału ownera (TTL decyzji, harmonogram odzysku).

**Definicja ukończenia:**
- polling 2 s, 1 s w IMPORTING, 30 s w AWAITING_DECISION, stop w fazach końcowych
- odpowiedź POST /decisions renderowana wprost, bez dodatkowego GET
- zero logiki procesu w przeglądarce — żadnego wyboru ścieżki

**Pliki:** `frontend`
**Specyfikacja:** [12](ingestion-conductor-design/12-ui-flow.md)

### U3 · Ekran przetwarzania z krokami i odrzutami

**PR:** `feat(ui): widok kroków sagi z licznikami i powodami odrzutów`  
**Priorytet:** P1 · **Status:** `open` · **Zależy od:** M3, U2 · **Odblokowuje:** —

Krok po kroku ze stanem i czasem, zamiast jednego statusu sesji. Odrzuty i duplikaty pokazane jako informacja (pomarańcz), nie jako awaria — z numerem linii, kodem błędu i id kolidującego cash change.

**Definicja ukończenia:**
- krok w toku, zrobiony, pominięty i nieudany mają różne ikony
- duplikat linkuje do istniejącego cash change
- czerwień zarezerwowana dla fazy FAILED

**Pliki:** `frontend`
**Specyfikacja:** [12](ingestion-conductor-design/12-ui-flow.md)

### U4 · Ekran decyzji: jeden ekran, jedno żądanie

**PR:** `feat(ui): ekran decyzji z rekomendacjami i pokryciem wartości`  
**Priorytet:** P1 · **Status:** `open` · **Zależy od:** S9, S16, U2 · **Odblokowuje:** —

Do siedmiu pytań per grupa, każde z licznikiem, sumą, trzema próbkami, rekomendacją i przełącznikiem zapamiętywania. Wszystkie odpowiedzi w jednym POST. Zamiast trzech dróg z v1 (accept-ai, mapowania po jednym, force-uncategorized) — jeden ekran, a pominięcie to po prostu Zatwierdź.

**Definicja ukończenia:**
- ekran mówi, jaki procent wartości pokrywają zadane pytania (S16)
- przycisk Pokaż kolejne 7 dla wyciągów kartowych
- informacja o TTL: po 24 h wchodzi rekomendacja, nic nie przepada
- tworzenie kategorii własnej i podkategorii z tego samego ekranu

**Pliki:** `frontend`
**Specyfikacja:** [12](ingestion-conductor-design/12-ui-flow.md)

### U5 · Ekran importu, sukcesu i atestacji

**PR:** `feat(ui): postęp importu i podsumowanie z oknem wycofania`  
**Priorytet:** P1 · **Status:** `open` · **Zależy od:** U2, Z2 · **Odblokowuje:** U8, U9, U10

Postęp jako stan sesji, nie jako długie żądanie — kartę można zamknąć. Podsumowanie pokazuje, co weszło ORAZ co pominięte i dlaczego, plus listę prowizorycznych. Atestacja musi powiedzieć wprost, że kończy okno wycofania.

**Definicja ukończenia:**
- ekran nie blokuje się na czas importu
- pominięte wiersze z powodem per wiersz
- przy atestacji ostrzeżenie o nieodwracalności i pozostały czas okna

**Pliki:** `frontend`
**Specyfikacja:** [12](ingestion-conductor-design/12-ui-flow.md)

### U6 · Ekrany porażki, importu częściowego i kompensacji

**PR:** `feat(ui): widoki PARTIALLY_IMPORTED, FAILED i COMPENSATED`  
**Priorytet:** P2 · **Status:** `open` · **Zależy od:** U2, W2, W5 · **Odblokowuje:** —

Trzy stany, które v1 pokazuje jednym komunikatem albo wcale. Częściowy import to wynik: ile weszło, co ponowić, co jest trwale nieimportowalne (obca waluta). Porażka mówi, na którym kroku padło i ile zostało w cash flow.

**Definicja ukończenia:**
- wiersze do ponowienia oddzielone od trwale nieimportowalnych
- porażka nazywa krok i stan cash flow
- kompensacja z potwierdzeniem i raportem, co zostało usunięte

**Pliki:** `frontend`
**Specyfikacja:** [12](ingestion-conductor-design/12-ui-flow.md)

### U7 · Sesja zamknięta: TTL, przerwanie, wygaśnięcie

**PR:** `feat(ui): widoki ABANDONED, EXPIRED i decyzji rozstrzygniętych po TTL`  
**Priorytet:** P2 · **Status:** `open` · **Zależy od:** S10, S15, U2 · **Odblokowuje:** —

Decyzja rozstrzygnięta po 24 h nie jest utratą: ekran pokazuje, co wybrano za ownera i pozwala to poprawić. W v1 ta sama sytuacja to skasowana sesja i stracony upload, czyli transformacja AI do zapłaty drugi raz.

**Definicja ukończenia:**
- lista tego, co zastosowano automatycznie, z oznaczeniem rekomendacji
- żadnego straszenia przy ABANDONED i EXPIRED
- wyjście zawsze istnieje: zacznij od nowa albo popraw w cash flow

**Pliki:** `frontend`
**Specyfikacja:** [12](ingestion-conductor-design/12-ui-flow.md)

### U8 · Ekrany trybu ciągłego

**PR:** `feat(ui): widoki dowgrywania kolejnych wyciągów`  
**Priorytet:** P2 · **Status:** `open` · **Zależy od:** S17, U5 · **Odblokowuje:** —

W trybie ONGOING ekrany mówią inne rzeczy: duplikaty to norma przy zachodzących wyciągach, ekran decyzji zwykle się nie pojawia, a zamiast Wycofaj jest Potwierdź saldo miesiąca. Przycisku wycofania NIE wolno pokazywać do czasu X2, bo rollbackImport odmawia poza SETUP.

**Definicja ukończenia:**
- brak przycisku Wycofaj w ONGOING, z wyjaśnieniem, co zamiast niego
- duplikaty prezentowane jako normalny wynik, nie ostrzeżenie
- ekran różnicy salda przy nieudanym potwierdzeniu

**Pliki:** `frontend`
**Specyfikacja:** [13](ingestion-conductor-design/13-import-ciagly.md)

### U9 · Ekran potwierdzenia salda i wyrównania

**PR:** `feat(ui): krok potwierdzenia salda po wgraniu, w trzech stanach`  
**Priorytet:** P1 · **Status:** `open` · **Zależy od:** S18, U5 · **Odblokowuje:** —

Wyciąg nosi saldo → sprawdzenie bezgłośne, zero kliknięć. Nie nosi → jedno pytanie, ale o saldo NA DZIEŃ OSTATNIEJ OPERACJI W PLIKU, nigdy o dzisiejsze. Jest różnica → kandydaci na przyczynę i trzy wyjścia, bo to trzy różne sytuacje: znam przyczynę i dopiszę, nie znam i chcę zgodne saldo, nie chcę teraz decydować.

**Definicja ukończenia:**
- wariant bezgłośny nie pokazuje ownerowi żadnego pytania, gdy różnica wynosi zero
- pytanie nazywa DATĘ, nie dzisiejszy dzień, i wyjaśnia dlaczego
- ekran różnicy pokazuje kandydatów, nie samą liczbę
- wyrównanie tylko po wyraźnym kliknięciu
- wariant po kwartale: jeden plik, kilka miesięcy, jedno pytanie, jedna korekta (mockup S10)

**Pliki:** `frontend`
**Specyfikacja:** [12](ingestion-conductor-design/12-ui-flow.md)

### U10 · Oś pokrycia danych

**PR:** `feat(ui): widok pokrycia z lukami i ich uznawaniem`  
**Priorytet:** P2 · **Status:** `open` · **Zależy od:** S20, U5 · **Odblokowuje:** —

Miesiące jako bloki: pokryty, luka, luka uznana. Odpowiada na pytanie, którego dziś nie da się zadać — jak daleko sięgają moje dane i czego brakuje. Przy luce ekran salda mówi, dlaczego wyrównanie jest niedostępne, i oferuje dwa wyjścia: wgraj brakujący wyciąg albo uznaj lukę z powodem.

**Definicja ukończenia:**
- oś pokazuje pokryte, brakujące i uznane okresy
- plik zapełniający lukę zapowiedziany przed importem
- uznanie luki wymaga wybrania powodu, nie samego kliknięcia OK

**Pliki:** `frontend`
**Specyfikacja:** [13](ingestion-conductor-design/13-import-ciagly.md)

### X1 · recategorize: dziś NIE MA jak poprawić kategorii importu

**PR:** `feat(cashflow-api): recategorize pojedynczo i zbiorczo, dla transakcji historycznych`  
**Priorytet:** P1 · **Status:** `open` · **Zależy od:** T3 · **Odblokowuje:** —

Zmierzone na kodzie: zaimportowanej transakcji nie da się przekategoryzować ŻADNĄ istniejącą drogą. /cash-flow/edit odmawia, bo validateDueDateRange wymaga dueDate w oknie activePeriod..+11, a import ustawia dueDate=paidDate (przeszłość); batch update cicho pomija, bo obsługuje tylko PENDING, a import jest CONFIRMED; reject cicho nic nie robi (onlyWhenIsPending); rollbackImport działa tylko w SETUP i kasuje cały import. Dwie z czterech prób kończą się CISZĄ, nie błędem.

**Definicja ukończenia:**
- metoda pojedyncza i zbiorcza w CashFlowModuleApi, z testem kontraktu
- operacja pomija validateDueDateRange — ta reguła pilnuje planowania, nie historii, i to jest zapisane w javadocu
- wariant zbiorczy obejmuje CONFIRMED, inaczej 147 wierszy to 147 zapisów całego dokumentu cash flow
- PODNIESIONE z P3: to nie udogodnienie, a warunek — bez tego AUTOPILOT obiecuje poprawę, której nie da się wykonać

**Pliki:** `vidulum-app-cashflow/cashflow-api/`, `vidulum-app-cashflow/cashflow/`
**Specyfikacja:** [13](ingestion-conductor-design/13-import-ciagly.md)

### X2 · deleteImported w cashflow-api → kompensacja selektywna

**PR:** `feat(cashflow-api): wycofanie wybranych cash changes zamiast całego importu`  
**Priorytet:** P1 · **Status:** `open` · **Zależy od:** W2 · **Odblokowuje:** —

rollbackImport kasuje cały import cash flow, więc compensations.importedCashChangeIds nie ma dziś czym być wykorzystane, a dwie sesje w jednym SETUP znaczą, że kompensacja jednej zabiera dane drugiej. Potrzebne, gdy wejdzie import przyrostowy w fazie OPEN, gdzie rollbackImport jest zabroniony.

**Definicja ukończenia:**
- metoda po liście id, z testem
- strażnik jednej sesji z S7 przestaje być konieczny
- PODNIESIONE z P3: w trybie ciągłym (specyfikacja 13) to jedyna droga do kompensacji, bo rollbackImport odmawia poza SETUP

**Pliki:** `vidulum-app-cashflow/cashflow-api/`, `vidulum-app-cashflow/cashflow/`
**Specyfikacja:** [10](ingestion-conductor-design/10-granice-artefaktow.md) §4

### X3 · Topic faktów i pierwszy konsument w reaktorze

**PR:** `feat(ingestion): topic faktów ingestion z konsumentem, który go czyta`  
**Priorytet:** P3 · **Status:** `open` · **Zależy od:** W4 · **Odblokowuje:** —

Dziewięć zdarzeń obserwacyjnych (start, kroki, decyzje, import, porażka, kompensacja) — ale TYLKO razem z pierwszym konsumentem w reaktorze. Dziś bank_data_ingestion emituje sześć zdarzeń, których nie czyta ani jeden @KafkaListener; dopisanie siódmego bez konsumenta to powtórzenie tego błędu.

**Definicja ukończenia:**
- konsument w reaktorze, nie poza nim
- test: brak topicu faktów, dopóki nie ma konsumenta

**Pliki:** `vidulum-app-ingestion/ingestion-conductor/`
**Specyfikacja:** [projekt](2026-10-24-data-ingestion-conductor-saga.md) §10

### X4 · Parytet z v1 i wyłączenie bank-data-ingestion

**PR:** `chore: wyłączenie bank-data-ingestion po osiągnięciu parytetu`  
**Priorytet:** P3 · **Status:** `open` · **Zależy od:** T3, T4, T5, T6 · **Odblokowuje:** X5

Stary modul żyje na /api/v1 przez cały czas migracji — to on jest warunkiem nietykalności adaptera. Po parytecie: usunięcie modułu, jego testów z cashflow-tests i zależności z bootstrapu. Bez użytkowników produkcyjnych to usunięcie, nie migracja.

**Definicja ukończenia:**
- lista funkcji v1 odhaczona przeciw testom v2
- reaktor bez vidulum-bank-data-ingestion zielony

**Pliki:** `vidulum-app-cashflow/bank-data-ingestion/`, `vidulum-cashflow-tests/`
**Specyfikacja:** [projekt](2026-10-24-data-ingestion-conductor-saga.md) §17

### X5 · Dokumentacja: CLAUDE.md i przewodnik manualny

**PR:** `docs: endpointy v2, cleanery i zakres budowania w CLAUDE.md`  
**Priorytet:** P3 · **Status:** `open` · **Zależy od:** X4 · **Odblokowuje:** —

Tabela endpointów, wiersz w tabeli cleanerów, wiersz w Deciding the scope dla rodziny ingestion, i przepisany przewodnik manualnego testu importu. CLAUDE.md jest blisko limitu 50 KB, więc dodanie trzeba opłacić skróceniem opisu v1.

**Definicja ukończenia:**
- wc -c CLAUDE.md poniżej 50 KB
- przewodnik manualny opisuje dwa żądania, nie jedenaście kroków

**Pliki:** `CLAUDE.md`, `docs/manual-testing/CASHFLOW_IMPORT_TEST_GUIDE.md`
**Specyfikacja:** [projekt](2026-10-24-data-ingestion-conductor-saga.md) §17

### X6 · Lista kontrolna parytetu v1 do v2

**PR:** `docs(ingestion): checklista parytetu — 20 endpointów v1 wobec v2`  
**Priorytet:** P3 · **Status:** `open` · **Zależy od:** T5 · **Odblokowuje:** —

X4 mówi wyłączyć v1 po parytecie, ale nie wylicza, co to parytet. Dwadzieścia endpointów v1 (staging, mapowania, klasyfikacja, import, rollback, finalize) trzeba odhaczyć wobec v2 albo świadomie uznać za niepotrzebne.

**Definicja ukończenia:**
- tabela endpoint v1 → odpowiednik v2 albo powód rezygnacji
- każdy wiersz wskazuje test v2, który to pokrywa

**Pliki:** `docs/features-backlog/ingestion-v2-tasks.md`
**Specyfikacja:** [10](ingestion-conductor-design/10-granice-artefaktow.md)

### X7 · Rachunek bankowy w kontrakcie cashflow

**PR:** `feat(cashflow-api): CashFlowSkeletonView wystawia rachunek cash flow`  
**Priorytet:** P0 · **Status:** **finished** · **Zależy od:** K3 · **Odblokowuje:** M7, M8, X9

CashFlow ma JEDEN bankAccount, więc Nest i Pekao to dwa osobne cash flow — ale skeleton nie wystawia rachunku, więc ingestion nie ma czym sprawdzić, czy wyciąg należy do tego cash flow. Jedno pole w widoku, bez którego walidacja z M8 jest niewykonalna.

**Definicja ukończenia:**
- dwa pola (BankAccountId bankAccount, Currency currency) i trzy metody (isSameAccount, refusalFor(Money), accepts(Money)) — kształt rozpisany w specyfikacji 11
- BankAccountId z shared-kernela, NIE BankAccountNumber z domeny cashflow — kontrakt nie ciąga iban4j i nie re-waliduje zapisanego numeru
- saldo NIE wchodzi: skeleton nosi kształt, nie zawartość, i musi zostać O(1)
- oba transporty wypełniają nowe pola; CashFlowSkeletonViewComponentTest pilnuje, że payload nie rośnie z historią
- isSameAccount tolerancyjne na brak prefiksu kraju — cztery postacie tego samego numeru w danych testowych

**Pliki:** `vidulum-app-cashflow/cashflow-api/`, `vidulum-app-cashflow/cashflow/`
**Specyfikacja:** [11](ingestion-conductor-design/11-znaleziska-z-danych.md)

### X8 · Endpoint atestacji miesiąca — opcjonalny po S18

**PR:** `feat(cashflow): atestacja miesiąca jako kontrola salda wobec wyciągu`  
**Priorytet:** P3 · **Status:** `open` · **Zależy od:** S17 · **Odblokowuje:** —

MakeMonthlyAttestationCommand i MonthAttestedEvent są w kodzie od dawna, ale nadawcę mają TYLKO w trzech generatorach testowych — nie ma endpointu. A ATTESTED to jedyny status blokujący import, więc dziś w trybie OPEN żaden miesiąc nigdy nie zostaje zamknięty i NIC nie sprawdza, czy saldo po wgraniu zgadza się z wyciągiem. Blokada jest, klucza nikt nie przekręca.

**Definicja ukończenia:**
- endpoint przyjmuje period i saldo z ostatniego wiersza wyciągu
- niezgodność zwraca RÓŻNICĘ i kandydatów na przyczynę: wiersze w obcej walucie, odrzucone, prowizoryczne
- po zgodności miesiąc jest ATTESTED i przestaje przyjmować import
- to ożywia polecenie bez nadawcy — ta sama klasa zaległości co forget przed R7

**Pliki:** `vidulum-app-cashflow/cashflow/`
**Specyfikacja:** [13](ingestion-conductor-design/13-import-ciagly.md)

### X9 · confirmBalance w cashflow-api

**PR:** `feat(cashflow-api): porównanie salda z bankiem jako operacja kontraktu`  
**Priorytet:** P1 · **Status:** `open` · **Zależy od:** X7 · **Odblokowuje:** S18

Kontrola salda po każdym wgraniu wymaga metody, której nie ma: kontrakt nie przenosi ani salda, ani porównania. Saldo MUSI zostać w cashflow — ten sam argument, który trzymał je poza skeletonem: konsument, który dostanie samą liczbę, zacznie sam poprawiać różnicę, a to utrwala błąd zamiast go pokazać. Wzór jest obok: AttestHistoricalImportCommandHandler liczy calculateCurrentBalance i różnicę u siebie.

**Definicja ukończenia:**
- confirmBalance(cashFlowId, asOf, declaredBalance, createAdjustment) → declared, calculated, difference, adjustmentId
- agregat dostaje wariant liczenia salda NA DZIEŃ — calculateCurrentBalance nie ma dziś filtra daty, a cash flow może mieć transakcje późniejsze niż ostatnia operacja w pliku
- wyrównanie powstaje tylko przy createAdjustment, z nazwą nazywającą okres, nie Balance Adjustment
- metoda nie zwraca samego salda — oddaje porównanie

**Pliki:** `vidulum-app-cashflow/cashflow-api/`, `vidulum-app-cashflow/cashflow/`
**Specyfikacja:** [13](ingestion-conductor-design/13-import-ciagly.md)

### X10 · Porządek w CashFlowModuleApi: jedna nazwa, cztery klastry

**PR:** `refactor(cashflow-api): jedna nazwa dla id źródłowego i kontrakt podzielony po konsumentach`  
**Priorytet:** P2 · **Status:** **finished (2026-12-28)** · **Zależy od:** — · **Odblokowuje:** —

Kontrakt ma dziewięć metod, a ZMIERZONA średnia użycia to **2,7 metody na konsumenta** — stąd atrapa `CashFlowApiDouble`, w której siedem z dziewięciu metod rzuca wyjątkiem. To objaw, nie przyczyna. **Po X4 znika v1**, jedyny konsument sześciu metod naraz, i kontrakt zostaje z siedmioma metodami w czterech czystych klastrach — dlatego porządek robi się wtedy, a nie wcześniej: dzielenie dziś objęłoby metody, które za chwilę stracą wywołania.

Macierz z 2026-12-27 (`bank-data-ingestion` znika w X4):

| konsument | metody |
|---|---|
| ~~bank-data-ingestion~~ | skeletonOf, exists, createCategory, importHistorical, rollbackImport, alreadyImported |
| recurring-rules | skeletonOf, appendExpected, deleteExpected, countCashChangesByStatus |
| ingestion-staging | skeletonOf, alreadyImported |
| ingestion-cashflow-writer | createCategory, importHistorical |
| ingestion-conductor | skeletonOf |
| bank-data-adapter | exists |

**Definicja ukończenia:**
- ✅ **ZROBIONE 2026-12-27 — jedna nazwa dla jednej rzeczy:** `sourceId` → `bankTransactionId`. Ta nazwa występuje w DWÓCH typach
  (`ImportedTransaction`, `ImportedTransactions.bySourceId`) i nigdzie indziej w repo, a ten SAM kontrakt
  po stronie zapisu mówi `bankTransactionId` (`HistoricalCashChange`). Uogólnienie „id systemu
  źródłowego" było sensowne, ale zastosowane w jednym miejscu z dwunastu jest synonimem, nie
  uogólnieniem. Ujednolicać na `bankTransactionId`, bo to słowo jest już kontraktem **tekstowym** w
  kolumnie kanonicznego CSV i w payloadzie na topicu — tych dwóch nie zmienia się tanio
- ✅ **ZROBIONE 2026-12-27 — i nie tylko nazwa, lecz typ:** powstał
  `common.BankTransactionId` w shared-kernelu, obok `CashChangeId`. **Nie waliduje formatu**, w
  przeciwieństwie do `CashChangeId`, który jest nasz i może wymagać `CC` + 10 cyfr: Pekao publikuje
  `C992600910921166`, Nest nie publikuje nic i intake hashuje wiersz do `FBC0750C18A28987`, a wzorzec
  odrzuciłby prawdziwy wyciąg. Nie waliduje też przy odczycie ze storage'u — to lekcja z
  `user_financial_profile`, gdzie pożyczony typ IBAN-u walidował przy każdym odczycie i jeden zapisany
  numer uczynił cały profil nieczytelnym. Nosi `@JsonValue`/`@JsonCreator`, bo przechodzi przez Kafkę,
  siedzi w Mongo i jest kluczem indeksu (lekcja `GroupKey`)
- **granica typu:** domena, kontrakty i zdarzenia trzymają typ; encja Mongo, DTO REST i kolumna CSV
  zostają tekstem, z konwersją na krawędzi — precedens `Compensations`, które trzyma stringi, „bo
  dokument Mongo nie może zależeć od cudzego typu wartości". Jeden wyjątek wymuszony kształtem:
  `IngestionRowEntity.original` to cały `CanonicalRow`, więc pole **jest** poddokumentem i ścieżka
  indeksu zmieniła się na `original.bankTransactionId.value` — indeks na starej ścieżce istniałby i nie
  pasowałby do niczego, czyli dokładnie ta awaria, o którą chodziło w F1
- ✅ **ZROBIONE 2026-12-28 — `exists` usunięte, i też nie czekało na X4.** Dwóch konsumentów, obu w v1,
  obaj pisali `if (!exists(id)) throw new CashFlowNotFoundException(id)` — czyli to, co `skeletonOf`
  robi samo. Zapis „po X4 zostaje jeden konsument (`bank-data-adapter`)" był **błędny**: tamten pomiar
  złapał `cacheService.exists` w adapterze, nie kontrakt
- **uzasadnienie tej metody było nieprawdziwe, zmierzone w obu transportach.** Javadoc twierdził, że
  kazanie wołającym pobrać skeleton „byłoby proszeniem o dane po to, by je wyrzucić". In-process
  `exists` robiło `repository.findById(id).isPresent()`, a `skeletonOf` `findById(id).orElseThrow(...)`
  — **ten sam odczyt**. Po HTTP oba wołały **ten sam** `fetch(cashFlowId)`, czyli ten sam GET i ten sam
  payload. Dane były pobierane tak czy inaczej; `exists` wyrzucało je o warstwę głębiej
- **semantyka NIE jest tożsama, i to był właściwy przedmiot analizy:** `exists` odpowiada „dokument
  jest", `skeletonOf` — „dokument jest **i daje się opisać**" (dereferencje rachunku i waluty,
  `requireNonNull` na pięciu polach widoku). Osiągalność rozbieżności wykluczona: rachunek jest
  obowiązkowy w obu komendach tworzących i waliduje IBAN, a **v1 już dziś woła `skeletonOf` na tych
  samych cash flow w siedmiu innych handlerach** — w tym w `StageTransactionsCommandHandler`, bez
  którego sesja stagingu nie może istnieć
- **kolejność: najpierw test, potem podmiana — bo strażnik nie miał pokrycia.**
  `BankDataIngestionErrorHandlingTest` sprawdzał brak sesji, zadania i mapowania, ale **nie brak cash
  flow**. Dopisane dwa przypadki 404; drugi pinuje też **kolejność sprawdzeń** na accept-ai (cash flow
  przed sesją), bo to jest zachowanie widoczne dla konsumenta. Przeszły z `exists` i przeszły po
  podmianie — inaczej jedynym dowodem byłoby przeczytanie kodu
- **kaskada:** oba handlery zeszły z kompozytu na wąskie interfejsy, więc `CashFlowModuleApi` został
  z **jedną własną metodą** — `rollbackImport`, jeden wołający, też v1. **X4 jest ostatnim powodem
  istnienia tego kompozytu**
- ✅ **ZROBIONE 2026-12-27 — odciążyć parę:** `sourceId` jest JEDNOCZEŚNIE kluczem mapy i polem wartości —
  `bySourceId.get("TXN1").sourceId()` musi zwrócić `"TXN1"`, ale nic tego nie pilnuje. Typ
  `ImportedTransactions` zostaje (niesie indeks, dzięki czemu `contains` ma sens), ale wartością może
  być samo `CashChangeId`. **Wykonane:** `ImportedTransaction` skasowane, mapa to
  `Map<String, CashChangeId> byBankTransactionId`, `all()` usunięte (woływały go tylko testy). Pełny
  reaktor zielony: 39 modułów, 2223 testy, 9:44

**Te dwa punkty nie wymagały X4** i zostały zrobione osobno; ②, ④ i ⑥ nadal czekają, bo `exists` ma
żywego konsumenta w v1, a podział po klastrach objąłby metody, które X4 kasuje.
- ✅ **ZROBIONE 2026-12-28 — podzielone po klastrach, i NIE czekało na X4.** Cztery interfejsy w
  jednym artefakcie (precedens obok: `cashflow-api` trzyma już `forecast/CashFlowForecastApi`), nazwane
  wzorcem repo `<Rzecz>ModuleApi` jak `PortfolioModuleApi` i `TradingModuleApi`:
  `CashFlowSkeletonModuleApi` · `CashFlowImportQueryModuleApi` · `CashFlowImportModuleApi` ·
  `CashFlowExpectedChangesModuleApi`. Kompozyt `extends` całą czwórkę, więc **v1, recurring-rules i
  oba transporty nie zmieniły ani linii** — jeden bean implementuje wszystkie, Spring wstrzykuje po
  typie. Granica pilnowana trzema regułami ArchUnit w `IngestionBoundariesArchTest` (pierwsza porcja
  **T2**), nie wyjątkiem rzucanym w locie
- **klastry wyszły inne, niż zakładała tablica.** Zakładano trzy, z `alreadyImported` w klastrze
  importu. Zmierzone zapotrzebowanie mówi co innego: staging potrzebuje `skeletonOf` **i**
  `alreadyImported`, a writer żadnego z nich. Gdyby `alreadyImported` siedziało z zapisem, staging
  odmawiałby trzech metod zamiast zera. Osobny interfejs ma też powód kosztowy: skeleton jest O(1)
  niezależnie od historii, `alreadyImported` rośnie z nią — a kontrakt odmawia bycia polem skeletonu
  dokładnie z tego powodu
- **`exists` i `rollbackImport` zostały na kompozycie** zamiast wejść do wąskich interfejsów, bo ich
  jedynym konsumentem jest v1. To skasowało dwie odmowy za darmo; `rollbackImport` przenosi się do
  `CashFlowImportModuleApi` przy W2
- **nazwy zmiennych poszły za typami, wedle reguły: pole = typ bez `Module`, lowerCamel** —
  `cashFlowSkeletonApi` · `cashFlowImportQueryApi` · `cashFlowImportApi` ·
  `cashFlowExpectedChangesApi`. Pierwsza wersja miała liczbę mnogą dla odczytu (`cashFlowSkeletons`)
  i pojedynczą dla zapisu (`cashFlowImport`), bo rozumowałem o danych — a pole trzyma **kontrakt**,
  nie dane, więc po dodaniu sufiksu `Api` liczba mnoga przestała mieć sens. Atrapy też przemianowane:
  dwie nazywały się `CountingCashFlowApi` w różnych modułach i robiły co innego
- **v1 celowo nietknięte:** dziewięć klas `bank_data_ingestion` nadal ma `CashFlowModuleApi cashFlowApi`.
  Biorą kompozyt i giną w całości w X4 — przemianowanie pola w module skazanym na usunięcie to praca do
  kosza razem z nim
- ✅ **ZROBIONE 2026-12-28 — `recurring-rules` też zawężone**, choć pierwotny zakres X10 tego nie
  obejmował: `CashFlowCategoryValidator` → `CashFlowSkeletonModuleApi`, `RecurringRuleExecutor` i
  `PreviewDeleteImpactQueryHandler` → `CashFlowExpectedChangesModuleApi`. **Po tym żaden moduł poza v1
  nie bierze kompozytu.**
- **samo zawężenie produkcji niczego by nie dowiodło.** Po podmianie pól testy przeszły od razu, co było
  sygnałem ostrzegawczym, nie sukcesem: trzy testy robiły `mock(CashFlowModuleApi.class)`, a mock
  kompozytu przechodzi przez wąski parametr, bo kompozyt go rozszerza. **Mocki również zawężone** —
  inaczej zawężenie kompilowałoby się i nie ćwiczyło niczego
- **przy okazji dwa defekty w kontrakcie:** javadoc `rollbackImport` **wisiał osierocony** nad
  `appendExpected` (dwa bloki pod rząd, metoda bez dokumentacji), a javadoc `importHistorical`
  twierdził „Not idempotent, and that is a real gap… a bank's transaction id has nowhere to go" —
  nieaktualne od poprzedniego dnia, bo `CashFlow.findImported` zwraca id z pierwszego importu.
  Kontrakt mówił konsumentom coś odwrotnego niż prawda
- ✅ atrapy w testach przestały mieć czego odmawiać — **T13 zrobione**, 47 odmów → 2
- ✅ **ZROBIONE** — `BootstrapWiresEveryModuleTest` sprawdza każdy z czterech interfejsów osobno plus
  `isSameAs`, że to jeden obiekt za wszystkimi. Sama asercja na kompozycie przeszłaby nawet wtedy, gdyby
  wąski interfejs zyskał drugą implementację widoczną tylko dla swoich konsumentów

**Czego NIE robić — zweryfikowane i odrzucone (Dziennik 2026-12-27):**
- ~~filtr po `CashChangeStatus`~~ — `bankTransactionId` ustawia wyłącznie import, import tworzy zmianę
  od razu jako `CONFIRMED`, odrzucenie wymaga `onlyWhenIsPending`, a `ARCHIVED` nie ustawia nikt.
  **Każdy wpis ma status `CONFIRMED`**, więc filtr przefiltrowałby zbiór o jednej wartości. Przypadek
  „wiersz wszedł i zniknął" obsługuje `rollbackImport`, który **usuwa** zmiany z agregatu zamiast je
  oznaczać
- ~~`alreadyImported(id, Collection<String> ids)`~~ — oba transporty i tak pobierają cały dokument
  (zmiany to osadzona tablica), a transport HTTP dzieli to żądanie ze `skeletonOf`. Zawężenie nie usuwa
  ani jednego bajtu z sieci, a kosztuje 402 id w żądaniu. Stałoby się sensowne dopiero, gdyby
  `alreadyImported` dostało własny endpoint
- ~~mapa po miesiącach~~ — konsument nie umie policzyć klucza: **M9** (która data rządzi miesiącem) jest
  otwarte, w Pekao 24 wiersze mają operację i księgowanie w RÓŻNYCH miesiącach, a proponowana reguła ma
  wyjątek zależny od stanu cash flow, którego staging nie zna. Pytanie „czy już to mam" dotyczy
  tożsamości operacji, nie jej miesiąca

**Pliki:** `vidulum-app-cashflow/cashflow-api/`, `vidulum-app-cashflow/cashflow/`
**Specyfikacja:** —

### T13 · Atrapy kontraktu cash flow: najpierw jedna, potem żadna

**PR:** `test(ingestion): jedna atrapa CashFlowModuleApi, a po podziale kontraktu żadna`  
**Priorytet:** P2 · **Status:** **finished (2026-12-28)** · **Zależy od:** — · **Odblokowuje:** —

`CashFlowApiDouble` to abstrakcyjna atrapa, w której **siedem z dziewięciu** metod rzuca
`UnsupportedOperationException`, a abstrakcyjne zostają te dwa pytania, które staging naprawdę zadaje.
Te odmowy nie są wypełniaczem — zapisują granicę modułu wykonywalnie: tworzenie kategorii należy do
writera, wycofanie do conductora, a test, który w którąś wejdzie, ma się wywrócić z nazwą metody zamiast
cicho przejść na nullu, jak zrobiłby to mock albo `return null`.

**Ale to jest objaw, nie rozwiązanie.** Atrapa symuluje granicę, której kontrakt nie wyraża — i znika
sama, gdy **X10** podzieli kontrakt po klastrach, bo moduł zależny od węższego interfejsu nie ma czego
odmawiać.

**ZROBIONE 2026-12-28 — i krok 1 okazał się niepotrzebny.** Zadanie zakładało dwa kroki: najpierw
ujednolicić atrapy, potem skasować po podziale kontraktu. Wykonany został **tylko krok 2**, bo podział
usuwa powód istnienia kroku 1: atrapa, która nie ma czego odmawiać, nie potrzebuje wspólnej klasy
bazowej. Krok 1 był też niewykonalny w zakładanym kształcie — sześć atrap siedzi w **trzech różnych
artefaktach Maven**, więc jedna wspólna wymagałaby zależności `test-jar`, których to repo nie używa.

**Zależność od X10 nie była prawdziwa.** Tablica twierdziła, że podział po klastrach musi czekać na
X4, bo objąłby `exists` i `rollbackImport`, „których główny konsument znika". Zmierzone: `exists` ma
dwóch konsumentów, obu w v1, a `rollbackImport` ma już właściciela w v2 (writer, specyfikacja 08).
Żadnej z nich X4 nie rozstrzyga — więc obie zostały na **kompozycie**, a cztery wąskie interfejsy
powstały od razu. Wcześniejszy pomiar twierdził, że `exists` przeżywa X4 dzięki `bank-data-adapter`;
to był fałszywy trafiony `cacheService.exists`, nie kontrakt.

**Wynik: 47 odmów → 2.**

| atrapa | moduł | przed | po |
|---|---|---|---|
| `StubCashFlowSkeletons` ×2 | conductor | 8 + 8 | 0 |
| `CashFlowApiDouble` | staging | 7 | **skasowana** |
| `CountingCashFlowReads` | staging | 7 | 0 |
| `RecordingCashFlowImport` | writer | 9 | 1 |
| `CountingCashFlowImport` | writer | 8 | 1 |

Dwie pozostałe są **odporne na podział interfejsu**: `ProvisionCategoriesService` i `ImportRowsService`
to dwie usługi jednego modułu o jednej roli, a test komponentowy ćwiczy jedną naraz. Zejście do zera
wymagałoby interfejsu per metoda. Obie noszą javadoc mówiący to wprost, żeby nikt nie uznał ich za lukę.

**Granica przeniesiona tam, gdzie da się jej pilnować.** To, co atrapy trzymały wykonywalnie
(„kategorie tworzy writer", „to nie sprawa ingestion"), żyło w komunikatach wyjątków i zniknęłoby
razem z plikami. Zastąpione trzema regułami ArchUnit w `IngestionBoundariesArchTest` — **pierwsza
porcja T2**.

**Reguły napisane najpierw w złym miejscu, i to pouczające.** Trafiły do
`ModuleBoundariesArchTest` w `vidulum-app` — gdzie **przeszły jako puste**, bo bootstrap nie zależy od
żadnego modułu rodziny conductora, więc reguła nie dopasowała ani jednej klasy. Wyłapał to sam
ArchUnit (`failOnEmptyShould`), nie przegląd kodu. Sabotaż potwierdził, że w nowym miejscu reguła
działa: wstrzyknięcie `CashFlowImportModuleApi` do conductora dało dwa naruszenia. Pierwsza próba
sabotażu była nierozstrzygająca, bo `install -DskipTests` **kompiluje** testy i build padł, zanim
zepsuty jar powstał — dopiero `-Dmaven.test.skip=true` przepchnął go do artefaktu.

**Definicja ukończenia:**
- ~~**krok 1:** `CountingCashFlowApi` w `ValidateRowsComponentTest` rozszerza `CashFlowApiDouble`~~
  — **wykreślone**, patrz wyżej.
  Dziś są **dwie atrapy jednego kontraktu**, a javadoc tej pierwszej twierdzi, że jest współdzielona —
  i kłamie, bo używa jej jeden test. Rzecz nie jest teoretyczna: `CashFlowModuleApi` zmieniła sygnaturę
  **dwa razy w trakcie pisania jednego testu** (2026-12-27: `alreadyImported` straciło argument,
  `createCategory` zyskało `boolean provisional`), a przy dwóch atrapach jedna z nich zawsze dowiaduje
  się o tym później
- **krok 2, po X10:** `CashFlowApiDouble` skasowane. Test, który potrzebuje tylko `skeletonOf`,
  implementuje interfejs z `skeletonOf` — bez ani jednej odmowy, bo nie ma czego odmawiać
- żaden test nie implementuje metody, której jego moduł nie ma prawa wołać
- granica, którą dziś trzyma atrapa, ma po X10 swoją regułę w **T2** — bo test, który zniknie, przestaje
  jej pilnować

**Pliki:** `vidulum-app-ingestion/ingestion-staging/src/test/`
**Specyfikacja:** —

## Dziennik

Co zrobione i czego się przy tym nauczyliśmy — wpis z datą na każdą zamkniętą porcję pracy.
Statusy mieszkają w tabelach wyżej, tu jest pamięć między sesjami.

### 2026-10-24 — analiza, projekt, specyfikacje, audyt granic (K1, K2, K3)

- **K1** Zmierzony stan obecny: cztery encje, **dwa** rekordy procesu, **trzy** równoległe maszyny
  stanów, 7 żądań usera do ingestion i ~40 potencjalnych punktów decyzyjnych na pliku testowym.
  Zaprojektowana saga w trybie orkiestracji z conductorem jako właścicielem jedynego rekordu
  procesu; redukcja do **2 żądań i ≤7 decyzji**.
- **K2** Dziesięć specyfikacji modułów z kontraktami, metodami i scenariuszami testowymi
  (~290 nazwanych przypadków, każdy z given → then).
- **K3** Audyt granic na kodzie: z dziesięciu krawędzi między sekcjami **osiem zostaje zerwanych**,
  jedna zwężona do kontraktu R, jedna unieważniła założenie projektu.

**Trzy rzeczy, które audyt zmienił, i warto o nich pamiętać przy implementacji:**

1. **Klasyfikacja nie może dostawać samych grup.** `CategorizationRequest` bierze
   `List<TransactionToCategorize>` i silnik grupuje sam po `effectiveMerchant()`; syntetyczni
   reprezentanci dałyby `transactionCount == 1` w sugestiach. Dlatego komenda nosi **klucze** grup, a
   worker dociąga wiersze przez `staging-api` (**L1**), a `GroupKey` musi być zgodny z
   `ContextMapping` silnika (**K11**).
2. **`createCategory` wołają dziś trzy sekcje**, każda z własnym `catch`. Po podziale wyłącznie
   writer (**Z1**) — i to jest najmocniejszy dowód, że ta granica jest prawdziwa.
3. **`TransactionCategorizationApi.forget` ma zero wywołań produkcyjnych** — metoda kontraktu bez
   konsumenta od F66. Pierwszym jest krok `UNLEARN` (**R7**).

**Potwierdzone pomiarem, nie przyjęte:** prefiks `/api/v2` jest darmowy — zero kolizji w repo,
`anyRequest().authenticated()` chroni go bez zmiany w `SecurityConfiguration`, CORS zarejestrowany na
`/**`, `ErrorHttpHandler` globalny, multipart 10 MB wystarcza na ~25 000 wierszy. **Jedyne sięgnięcie
tej rodziny do shared-kernela to nowe `ErrorCode`** — stąd **K9** jednym commitem, bo każdy taki
commit to pełny przebieg reaktora.

**Dwie luki w `cashflow-api`, od których zależą dwa tryby pracy** (**X1**, **X2**): brak
`recategorize` blokuje domyślny `AUTOPILOT`, brak `deleteImported` wymusza strażnika jednej sesji na
cash flow w SETUP (**S7**). Obie mają pokrycie w domenie — to rozszerzenie kontraktu, nie projekt w
agregacie.

### 2026-10-24 — audyt samej dokumentacji: cztery luki blokujące

Sprawdzenie, czy świeża sesja uniesie K4, K5, K9 i T1 mając tylko CLAUDE.md. **Mocne:** 228
nazwanych przypadków testowych z given → then, granice zmierzone na kodzie, łańcuch wejścia działa.
**Blokujące, dopisane jako zadania:**

- **K12** — **pliku kanonicznego 402-wierszowego nie ma w repo.** Ten w zasobach jest surowy
  (zaczyna się od `Numer rachunku:`), a jedyny kanoniczny ma 23 wiersze i **11 kolumn**, czyli stary
  nagłówek bez `merchant`, `paymentMethod` i `classification`. Specyfikacje 02 i 09 stoją na pliku,
  który nie istnieje.
- **K13** — **jeden klucz konfiguracyjny na całą rodzinę.** Progi, TTL, `maxAttempts`, backoff,
  deadline kroku, rozmiar chunka i retencja topiców nie mają ani nazw, ani domyślnych.
- **K14** — pięć wyników kroków ma tylko podpis w tabeli, bez pól.
- **S13** — tabela przejść sagi istnieje wyłącznie jako dwadzieścia nazw testów.
- **T12** — `MutableClock` nie istnieje w repo, a testy TTL go wymagają; `FixedClockConfig` siedzi w
  innym artefakcie.
- **X6** — „parytet z v1" nie wylicza dwudziestu endpointów do odhaczenia.

**Poprawione od razu, bo wprowadzało w błąd:** wszystkie liczby z przykładu (38 grup, 9/29, 18/8/3,
11 kategorii, 381/15/6) są **ilustracyjne, nie zmierzone** — nie dało się ich zmierzyć, bo fixture z
K12 nie istnieje. W definicjach ukończenia zastępują je asercje niezmiennikowe (suma `valueShare` ≈ 1,
liczba grup = liczba unikalnych kluczy, `total = valid + duplicate + rejected`), a konkretne liczby
wolno wpisać **po** pierwszym przebiegu na prawdziwym fixture.

### 2026-10-24 — fixture kanoniczny dla dwóch banków (K12 zrobione)

Klucza do modelu nie było, więc rolę, którą w adapterze gra model, odegrałem sam: najpierw
profilowanie obu wyciągów (typy operacji, kategorie, najczęstsi kontrahenci), potem **reguły
mapowania kolumn i enrichmentu wypisane w `tools/fixtures/make_canonical_csv.py`**. To nie jest
przebieg produkcyjnego pipeline'u i README przy fixture'ie mówi to wprost — ale jest
deterministyczne, darmowe i sprawdzalne.

- **`nestbank-canonical.csv`** — 402 wiersze, 2023-01-13 … 2025-12-31, PLN.
- **`pekao-canonical.csv`** — 791 wierszy, 2025-01-11 … 2026-01-09, PLN + **2 wiersze EUR**.
- **`CanonicalFixtureMatchesRawStatementTest`** (4 testy, bez Springa, 0,08 s) pinuje oba pliki
  wobec źródła. Najmocniejsza asercja: sumy Nest zgadzają się **co do grosza z metadanymi samego
  banku** (`1217096.34` i `-1141912.03`), czyli przepisanie nie zgubiło pieniędzy.
- **`CanonicalCsvFixtureGenerator`** czeka na klucz (`@EnabledIfEnvironmentVariable`) i bez niego
  pomija się w 0,002 s. Różnica między jego wynikiem a regułowym będzie miarą tego, co wnosi model.

**Trzy rzeczy, których nie dało się przewidzieć bez tych danych:**

1. **Udokumentowany fallback na `bankTransactionId` koliduje.** `hash(operationDate + amount + name)`
   zlepia **30 z 402** wierszy Nest w 13 grup — trzy osobne prowizje 10 zł tego samego dnia różnią
   się tylko saldem po operacji. Import keyowany takim id uznałby 17 z nich za duplikaty i cicho
   pominął. Fixture dokłada saldo do skrótu; **K6** ma to naprawić w kodzie.
2. **Liczby z projektu były zawyżone w jedną stronę i zaniżone w drugą.** Zmierzone: Nest **22
   grupy** (szacowałem ~38) i **4** pokrywają 90 % wartości; Pekao **165 grup** i **35** pokrywa
   90 %. Czyli `maxQuestions = 7` i `askOnlyTopShareOfValue = 0.9` są na wyciągu kartowym
   **sprzeczne** — nowe pytanie 6 w §18 projektu.
3. **Pekao nadaje ten sam numer referencyjny obu stronom przelewu wewnętrznego** (`1342556624908662`,
   +30 i −30 PLN). Jedyny duplikat w 791 wierszach jest prawdziwy i jest zapinowany testem, bo to
   gotowy przypadek dla deduplikacji — i pytanie, czy idempotencja po samym id nie gubi drugiej
   strony.

Plus dwa defekty danych złapane przez test pinujący, nie przez przeglądanie: siedem wierszy opłat
Pekao ma **puste pole kontrahenta** (`name` jest w kontrakcie wymagane, więc spada na tytuł), a kwoty
≥ 1000 mają **spację jako separator tysięcy** (`3 000,00`).

### 2026-10-24 — wyciąg Pekao wywraca pięć rzeczy (M7, M8, M9, M14, K15, X7, R9, R10)

Cały projekt był mierzony na Nest: 402 wiersze, przelewowy, jedna waluta, cztery wartości kategorii
banku. Pekao jest **innym kształtem danych** — 791 wierszy, kartowy, 36 kategorii semantycznych, dwie
waluty — i to on pokazał pięć rzeczy, których Nest nie mógł pokazać.

1. **Wiersz w obcej walucie cicho psuje saldo, i to nie jest wina ingestion.**
   `Money.plus` to `new Money(amount.add(other.amount), currency)` — kwota z drugiej strony, waluta z
   tej, zero kontroli. Ścieżka importu w cashflow nie patrzy na walutę ani razu. Dwa wiersze EUR w
   Pekao wejdą do złotówkowego cash flow jako **+34,32 PLN**, a user dowie się przy atestacji, jako
   `CASHFLOW_BALANCE_MISMATCH` bez wyjaśnienia. **Money.plus liczy też wyceny portfela i pnl**, więc
   to defekt szerszy niż ingestion → **K15** (shared-kernel, razem z K9) i **M7** (odrzucenie wiersza
   przy walidacji, bo tam user to zobaczy).
2. **Pekao to drugi cash flow, a nic tego nie pilnuje.** `CashFlow` ma **jeden** `bankAccount`, a
   okresy obu wyciągów nachodzą się na cały 2025 rok — więc import Pekao do cash flow Nest
   przechodzi po cichu. I nie da się tego sprawdzić przez kontrakt, bo `CashFlowSkeletonView` **nie
   wystawia rachunku** → **X7** (jedno pole w widoku) i **M8** (walidacja).
3. **24 wiersze przechodzą przez granicę miesiąca.** `operationDate ≠ bookingDate` w 292 z 791
   wierszy, a w 24 daty są w różnych miesiącach. W Nest taki wiersz jest **jeden**, dlatego problem
   nie wyszedł. Projekt nigdy nie wybrał, która data rządzi miesiącem → **M9**, razem z regułą dla
   miesiąca zaatestowanego, bo inaczej wyciąg ściągnięty w styczniu traci grudniowe operacje
   zaksięgowane po atestacji.
4. **Co trzecia kategoria Pekao jest generyczna** (`Inne` 173, `Bez kategorii` 92 z 791). Priorytet 0
   drabiny dopasowałby je bezpośrednio, wrzucając 173 wiersze do kosza i mijając wzorce oraz AI.
   Kontrakt silnika już zna to pojęcie, moje specyfikacje nie znały → **R9**.

Plus jedno mniejsze: plan kategorii dla Nest ma **4** pozycje, dla Pekao **38**, z czego 11 dotyczy
grup po 1–2 transakcje — jeden wyciąg kartowy zaśmieca drzewo kategorii na stałe, bo kategorie
zostają nawet po wycofaniu importu → **R10** (próg tworzenia).

**Wniosek metodyczny, ważniejszy od każdego z tych punktów:** pięć z ośmiu nowych zadań to
rzeczy, których **nie dało się zobaczyć na jednym banku**. Drugi wyciąg kosztował jeden plik i
pół godziny pomiarów, a znalazł defekt w shared-kernelu, brakujące pole w kontrakcie cashflow i dwie
reguły walidacji, których w projekcie nie było.

### 2026-10-24 — skeleton zna swój rachunek i walutę (X7 zrobione)

Zmiana zaprojektowana w [specyfikacji 11](ingestion-conductor-design/11-znaleziska-z-danych.md) i
wprowadzona: **dwa pola i trzy metody.**

```java
BankAccountId bankAccount,   // nie BankAccountNumber: kontrakt nie ciąga iban4j
Currency currency,           // waluta rachunku, nigdy saldo
boolean isSameAccount(BankAccountId candidate);
Optional<BusinessException> refusalFor(Money money);
boolean accepts(Money money);          // refusalFor dla wołających, którym wystarczy werdykt
```

**Waluta jako `Currency`, nie `String`** — pierwszy szkiec specyfikacji mówił `String`, i to był ten
sam błąd, przed którym broni „Don't let a port invent a poorer type" w CLAUDE.md: oba końce trzymają
`Currency`, więc kontrakt pośrodku nie ma powodu schodzić do tekstu. Inaczej niż w wierszu
kanonicznym, gdzie `String` zostaje **celowo**, bo tam waluta jest kolumną CSV — tą samą regułą,
którą `TransactionClassification` przekracza granicę jako tekst.

**Jeden nowy typ jednak wszedł**, więc zapis „zero nowych typów" był nieścisły:
`CurrencyMismatchException` w `cashflow-api/error/` — bez niego `refusalFor` nie ma czym odmówić.

- **`isSameAccount` jest tolerancyjne, bo dane tego wymagają.** Ten sam rachunek występuje w czterech
  postaciach (NRB 26 znaków, NRB z apostrofem, IBAN 28 znaków, IBAN ze spacjami); `BankAccountId`
  normalizuje spacje i wielkość liter, ale **nie prefiks kraju**. Reguła: gdy prefiks ma dokładnie
  jedna strona, porównanie leci bez niego; gdy obie — pełne, żeby `DE61…` nie zlało się z `PL61…`.
- **`refusalFor(Money)` oddaje odmowę, nie rzuca** — tym samym idiomem co `ImportWindow.refusalFor`,
  bo zapis chce wyjątku, a staging chce `ErrorCode` przy wierszu i jedzie dalej.
- **Saldo nie weszło i to było świadome**: skeleton nosi kształt, nie zawartość, a oba dodatki są
  O(1), więc obietnica „payload nie rośnie z historią" stoi.
- **Oba transporty wypełniają nowe pola.** HTTP czyta rachunek jako **tekst** (trzy zagnieżdżone
  rekordy z `@JsonIgnoreProperties`), bo deserializacja domenowego `BankAccount` uruchomiłaby
  walidację iban4j **na każdej odpowiedzi** — to jest ta wpadka, którą CLAUDE.md zapisuje przy
  profilu finansowym.

**Jeden kod błędu musiał wejść od razu:** `CASHFLOW_CURRENCY_MISMATCH`.
`ErrorHttpHandler` mapuje go sam, bo ma handler na `BusinessException` i czyta `getErrorCode()`.
**K9 schodzi więc z ośmiu kodów na siedem.**

Zmiana rekordu wywaliła **6 miejsc konstrukcji w testach** — i to był cel, nie koszt: dwa w
`cashflow-api`, po jednym w `bank-data-ai-categorization-api`, `cashflow`, `bank-data-ingestion` i
`recurring-rules`. Kod produkcyjny skompilował się od razu, bo oba transporty poprawiłem razem z
kontraktem. Testy kontraktu: **44** w module (było 37), z czego **15** w `CashFlowSkeletonViewTest`; nowe siedem
pokrywa cztery postacie numeru, kolizję dwóch krajów, odmowę waluty z kodem i komunikatem oraz
wymagalność obu pól.

**Jedna rzecz wyszła dopiero w kodzie i jest nieoczywista:** `Currency` to klasa Lomboka z
konstruktorem bezargumentowym, więc `new Currency()` przechodzi, a `getId()` jest wtedy `null`. Bez
`Objects.requireNonNull(currency.getId(), …)` **każda odmowa waluty wysypałaby się na NPE w
`equalsIgnoreCase`** — walidacja chroniąca import byłaby jego nową przyczyną awarii. Sprawdzenie
samego `currency != null` tego nie łapie, i to jest cała lekcja.

### 2026-10-24 — import ciągły: przewidziany w cashflow, nieprzewidziany w ingestion (S17, X8, U8)

Pytanie: *jak wgrywać kolejne wyciągi, gdy cash flow jest już OPEN?* Pomiar dał odpowiedź
ciekawszą niż tak/nie i jest w [specyfikacji 13](ingestion-conductor-design/13-import-ciagly.md).

**Cashflow to przewiduje w trzech miejscach:** `ImportWindow` w OPEN odrzuca tylko przyszłość;
`MonthStatuses.acceptsImportAt` dopuszcza `ACTIVE` **i** `ROLLED_OVER`, a javadoc tego drugiego mówi
wprost *„allows gap filling — importing missed transactions from bank statements"*; v1 ma komentarz
*„ongoing sync/gap filling"* i odmawia tylko przy `isClosed()`.

**Ale jedna blokada jest wyłączona przez przypadek.** `ATTESTED` to jedyny status, który odmawia
importu, a jedyna komenda, która go ustawia — `MakeMonthlyAttestationCommand` — ma nadawcę
**tylko w trzech generatorach testowych** i żadnego endpointu. Więc w trybie OPEN żaden miesiąc nigdy
nie zostaje zamknięty, a wraz z tym **nie istnieje żadna kontrola, czy saldo po wgraniu zgadza się z
wyciągiem**. Blokada jest, klucza nikt nie przekręca. To ta sama klasa zaległości co `forget` przed
R7 → zadanie **X8**.

**Czego nie ma w projekcie v2:** sesja nie zna trybu (**S17**), kompensacja nie działa poza SETUP
(mockupy S4–S6 obiecują *Wycofaj*, którego backend odmówi → **X2 podniesione z P3 na P1**, a UI nie
pokazuje przycisku do tego czasu → **U8**), brak domknięcia i kontroli salda (**X8**), a reguła daty
**M9** przestaje być przypadkiem brzegowym: w backfillu to 24 wiersze na 791, w trybie ciągłym każdy
wyciąg z początku miesiąca nosi operacje poprzedniego, zaksięgowane po jego zamknięciu.

**Wniosek, który warto zapamiętać:** import ciągły jest dziś **możliwy, ale niekontrolowany** —
przechodzi zawsze i nic nie weryfikuje wyniku wobec banku.

### 2026-10-24 — wyrównanie salda przy wgraniu zdejmuje dwa zadania (S18, S19)

Propozycja ownera: pytać na koniec wgrania o saldo konta i dopisywać różnicę jako korektę, bo owner
może logować się raz na kwartał. **Jest trafna i mechanizm już istnieje — tylko odpala się raz.**
`AttestHistoricalImportCommand` ma flagę `createAdjustment`, agregat tworzy cash change
`Balance Adjustment` (CONFIRMED, Uncategorized, `bankTransactionId = null`), a projekcja dokłada go do
miesiąca `ACTIVE`. Uogólnienie na każde wgranie to **S18**.

**Znalezisko po drodze: bank często mówi nam saldo, a my je wyrzucamy.** Wyciąg Nest ma kolumnę
`Saldo po operacji`, której ostatnia wartość to **76 047,25** — dokładnie ta liczba, którą przewodnik
manualnego testu każe testerowi **przepisać ręcznie**. Format kanoniczny nie ma kolumny salda, więc
kontrola, która mogła być darmowa i bezgłośna, wymaga pytania. Pekao tej kolumny nie ma → pole
opcjonalne (**S19**).

**Pułapka, którą trzeba nazwać w implementacji:** pytanie *„czy to aktualne saldo konta?"* dla pliku
kończącego się dwa dni wcześniej **psuje dane**. Owner potwierdza saldo z dziś, system robi korektę na
250 zł, a w następnym pliku te same transakcje wchodzą normalnie — **policzone dwa razy**. Pytanie
musi brzmieć: *saldo na dzień ostatniej operacji w pliku*.

**Owner logujący się raz na kwartał jest obsłużony bez żadnych dodatków:** `MonthlyRolloverScheduler`
(cron `0 0 2 1 * *`, z nadrabianiem) przesuwa miesiące po stronie serwera, a `IMPORTED` i
`ROLLED_OVER` przyjmują import, więc plik za trzy miesiące wchodzi bez przeszkód. Koszt: korekta
trafia do miesiąca **wgrania**, nie błędu — suma jest poprawna, pojedynczy miesiąc nie, i korekta musi
o tym mówić nazwą.

**Co z tego schodzi:** **X8** (atestacja miesiąca) przestaje być wymogiem kontroli → P3, a **M9**
traci powód dla wyjątku, bo nic nie staje się `ATTESTED` → P2. To rzadki przypadek, w którym
propozycja **zdejmuje** zadania, a nie dokłada.

### 2026-12-18 — fundament reaktora i kody błędu (K4, K9)

- **K4** Agregator `vidulum-app-ingestion` z **dziewięcioma** modułami i szkieletowymi pomami.
  Reaktor policzony i sprawdzony: rodzina wchodzi **po grupie cashflow, przed `market`**, czyli na
  długo przed `vidulum-cashflow-tests`. 39 pozycji w reaktorze zamiast 30.
- **K9** Osiem `ErrorCode` jednym commitem, własna sekcja `// Ingestion v2` trzymana osobno od kodów
  v1 — tamte odejdą razem z `bank-data-ingestion` (X4). Pełne `./mvnw clean test`: **1533 testy,
  zero porażek, 8:02 min**, zapłacone raz.

**Trzy rzeczy zmierzone przy okazji, warte zapamiętania:**

1. **Kodów jest osiem, nie siedem.** Tytuł K9 zakładał, że ósmą stałą jest
   `CASHFLOW_CURRENCY_MISMATCH` z X7. Sprawdzone stała po stałej: tamtego kodu **nie ma na liście
   §6** (siedzi w sekcji CashFlow, linia 40), a **żadnego z ośmiu §6 nie było w enumie**. Dodanie
   siedmiu zostawiłoby ósmą na drugi pełny przebieg reaktora — dokładnie to, czemu to zadanie ma
   zapobiegać. DoD poprawione.
2. **`HttpStatus.GONE` (410) nie występował w `ErrorCode` ani razu**, a `INGESTION_SESSION_EXPIRED`
   go potrzebuje. Sprawdzone przed edycją, czy coś tego nie rozbije: `ApiError.of()` robi
   `errorCode.getHttpStatus().value()`, bez żadnego `switch` po statusach, więc 410 przechodzi **bez
   zmiany w `ErrorHttpHandler`**. Nie istnieje też żaden test pinujący `ErrorCode.values()`, czyli
   dopisanie stałych niczego nie psuje, ale i niczego samo nie potwierdza.
3. **W repo są dwie konwencje nazw katalogów** i trzeba było wybrać świadomie: `market/` trzyma
   katalog z prefiksem (`market/vidulum-exchange-api/` = artifactId `vidulum-exchange-api`), a
   `vidulum-app-cashflow/` bez (`cashflow-api/` = artifactId `vidulum-cashflow-api`). Rodzina idzie
   za wzorcem cashflow, bo tak pokazuje §8 projektu i tabela w indeksie: katalog
   `ingestion-canonical/`, artifactId `vidulum-ingestion-canonical`.

**Dziewięć modułów w agregatorze, nie dziesięć.** Tytuł PR mówi „dziesięcioma", bo liczy całą
rodzinę. `vidulum-ingestion-tests` **świadomie nie trafia do agregatora**: potrzebuje *działającego*
cash flow, czyli implementacji `vidulum-cashflow`, a gdyby mieszkał wewnątrz grupy, worker zyskałby
krawędź do implementacji, której nie wolno mu widzieć. Siada obok `vidulum-cashflow-tests` w roocie
i powstaje z zadaniem **T1** — tak jak mówi specyfikacja 09.

**Czego K4 celowo nie zrobiło:** pomy modułów nie deklarują ani jednej zależności. „Dwie zależności"
w K5 i „trzy" w K7 są częścią *tamtych* definicji ukończenia, więc wpisanie ich teraz zabrałoby
asercję zadaniu, które ma ją postawić.

**Dług do rozliczenia przy X5:** CLAUDE.md mówi „full reactor, ~7min, **21 modułów**" — od dziś
pozycji jest 39, a czas 8 minut. Liczba była nieaktualna już wcześniej (30 pozycji), więc to poprawka
do zrobienia razem z resztą dokumentacji, nie osobno.

### 2026-12-18 — słownik, parser i protokół (K5, K6, K7, K8)

Trzy pierwsze artefakty rodziny mają kod: **121 testów, 5 sekund, zero Dockera**. Cały reaktor
zielony — **1654 testy, 8:33 min**.

- **K5** `ingestion-canonical`: `CanonicalRow` (17 pól, 12 metod `effective*`),
  `TransactionClassification`, `PaymentMethod`, `CanonicalColumns`, `GroupKey`. 37 testów, zależności
  dokładnie dwie, zero rodziny ingestion na classpathie.
- **K6** `ingestion-intake`: `CanonicalCsvParser.parse(byte[], Charset)`, `ParseResult/ParseError`,
  `PolishBankPaymentMethods`, `BankTransactionIdFallback`. 38 testów, w tym **oba prawdziwe wyciągi
  (1193 wiersze) bez ani jednego błędu wiersza**.
- **K7 + K8** `ingestion-conductor-api`: protokół — 12 komend, 12 gniazd, 13 wyników, `StepReply`,
  `StepOutcomes`. 46 testów, w tym refleksyjne i pełny round-trip każdej komendy.

**Cztery defekty kontraktu, które znalazł dopiero round-trip — każdy wysadziłby komunikat na
topicu**, i żadnego nie dałoby się zobaczyć czytaniem kodu:

1. **`StepOutcome` serializował się i nie dawał odczytać.** Sealed interface bez dyskryminatora:
   „cannot construct instance of StepOutcome (no Creators)". Dopisane `@JsonTypeInfo` + `@JsonSubTypes`
   z **wypisanymi nazwami**, nie dedukcją — zmiana nazwy klasy Javy nie ma prawa po cichu zepsuć
   parsowania odpowiedzi wszystkich workerów. Nazwę wolno dodać, nigdy zmienić.
2. **Metody wyliczane jechały na drucie jako dane.** Jackson czyta `isX()` na rekordzie jako
   właściwość, więc `CanonicalRow.isAutoCategorizeable()` szło w każdym komunikacie jako
   `autoCategorizeable` i było odrzucane przy odczycie — konstruktor kanoniczny takiego parametru nie
   ma. `@JsonIgnore` w pięciu miejscach (`CanonicalRow`, `CategoryPlanEntry`, `CategoryPlan`,
   `RowsImported`, `ValidateRows`).
3. **`Map<GroupKey, Resolution>` nie dawało się odczytać** — Jackson nie ma deserializatora klucza dla
   rekordu. `GroupKey` dostał `@JsonValue` + `@JsonCreator`: klucz, który jest jednym stringiem, ma
   wyglądać jak jeden string.
4. **`CategorySnapshot` trzeba było przeprojektować, i zdecydował o tym drut.** Pierwszy kształt miał
   `Map<TypedCategory, CategoryName> parents` — ta sama blokada co wyżej. Rodzic przeniesiony na
   `CategoryEntry`, mapa zniknęła, a wyszukiwanie iteruje: cash flow ma dziesiątki kategorii, nie
   tysiące.

**Jedna teza obalona pomiarem, i warto o tym pamiętać.** Napisałem w komentarzu, że
`USE_BIG_DECIMAL_FOR_FLOATS` jest tym, co ratuje skalę `Money`. **Nieprawda** — mapper bez tej flagi
round-trypuje `1234.50` tak samo dokładnie, bo pole `Money.amount` jest zadeklarowane jako
`BigDecimal` i liczba nigdy nie przechodzi przez `double`. Flaga rządzi odczytem do celu
**nietypowanego** (`Object`, `Map`). Test został, bo ta różnica jest praktyczna: generyczny konsument,
log albo inspektor DLQ czytający ten protokół do mapy **potrzebuje** flagi, a ten czytający do
rekordów nie.

**Co naprawdę gubi dane, to strefa czasowa — i trzeba trzech ustawień, nie jednego.** Wyłączenie
`ADJUST_DATES_TO_CONTEXT_TIME_ZONE` samo nie wystarczyło: strefy nie było już przy zapisie, bo
`JavaTimeModule` pisze `ZonedDateTime` jako znacznik, a nawet jako ISO niesie **offset**, nie strefę,
dopóki nie włączy się `WRITE_DATES_WITH_ZONE_ID`. Offset to nie strefa — `+01:00` to Warszawa w
styczniu i pomyłka w lipcu. To ta sama strata, którą port ingestion już raz przeżył.
**Kto konfiguruje serializator brokera (S12), musi ustawić wszystkie trzy** — zapisane w javadocu
testu.

**Dwie rozbieżności w tablicy, obie poprawione w definicjach ukończenia:**

- **K8 to 12 par, nie 11.** Tytuł jest sprzed dopisania `CONFIRM_BALANCE`; `PARSE` świadomie nie ma
  komendy ani gniazda, bo intake jest liściem bez Springa i conductor woła go w procesie. §10
  dokumentu nadrzędnego wymienia dokładnie 12.
- **K6: przepis na `bankTransactionId` rozstrzygnięty inaczej, niż zakładała uwaga w zadaniu.**
  Ani saldo, ani numer linii — **wszystkie 17 kolumn**. Pomiar: przepis z dokumentu zlepia 17 wierszy
  Nest i 19 Pekao (nie 30, jak mówiła uwaga), pełny wiersz zlepia **zero na 1193**. Numer linii odpada,
  bo nie jest własnością transakcji: przy nachodzących zakresach ten sam przelew stoi w innej linii i
  wszystkie 61 duplikatów wyglądałoby na nowe, czego wprost wymaga `shouldAcceptOverlappingDateRanges`.
  Saldo odpada, bo to dopiero S19, a Pekao go nie publikuje.

**Dwie decyzje podjęte po drodze, warte zapisania:**

- **Parser sprawdza nagłówek, a nie ustawia go.** Ten, który zastępujemy, *nadaje* nagłówek z prywatnej
  tablicy, więc plik z właściwą liczbą kolumn w złej kolejności jest mapowany po pozycji bez słowa —
  kwoty lądują w datach. Tu niezgodność z `CanonicalColumns.HEADERS` to odmowa pliku.
- **`MM/dd/yyyy` wypadło z listy formatów daty.** Stary parser je przyjmuje obok `dd/MM/yyyy`, więc
  każda data, której dzień jest ≤ 12, parsuje się pod oboma i wygrywa pierwszy. Dwa odczyty
  `03/04/2023` to nie tolerancja, to rzut monetą o to, w którym miesiącu wyląduje transakcja.

**Dług, świadomy:** `GoldenCanonicalFileTest` czyta fixture'y **ścieżką w repozytorium**
(`../../vidulum-cashflow-tests/...`), bo intake nie może zależeć od modułu, który zależy od
`vidulum-cashflow`. Kopia 108 KB CSV rozjechałaby się z tą, którą
`CanonicalFixtureMatchesRawStatementTest` pinuje wobec surowego wyciągu. **Do rozstrzygnięcia w T1**:
gdy powstanie `vidulum-ingestion-tests`, fixture'y kanoniczne należą do rodziny ingestion, a nie do
modułu testowego cashflow — i ta ścieżka znika razem z przenosinami.

### 2026-12-18 — kontrakt wierszy i rekord procesu (K10, K14, M1, S1)

Cały reaktor zielony: **1717 testów, 10:01 min**. Rodzina ingestion: **184 testy w ~7 s, bez Dockera**.

- **K10, K14** oznaczone zrobionymi — **dowiezione razem z K7/K8**, nie wykonane osobno. K10: 23 metody
  testowe pokrywające wszystkie 16 przypadków z tabeli specyfikacji 03. K14: wszystkie 13 wyników mają
  pełne sygnatury, a `stepOutcomePermitsExactlyTheOutcomesOfDeclaredSteps` pilnuje zgodności w obie
  strony. Nie dało się napisać K8 bez pól wyników ani zobaczyć, że `StepOutcome` się nie
  deserializuje, bez round-tripu.
- **M1** `ingestion-staging-api`: `IngestionRowsApi`, `StagedRowView`, `RowFilter`, `RowPage`,
  `RowCounts`, `ValidationStatus`. 14 testów.
- **S1** `ingestion-conductor`: `IngestionSessionEntity` + `IngestionPhase`, `AutonomyPolicy`,
  `StepRecord`, `RowCounters`, `GroupRecord`, `DecisionRecord`, `Compensations`, `BalanceCheck`,
  repozytorium domenowe, repozytorium Mongo i `DataCleaner`. 49 testów.

**Cztery decyzje podjęte po drodze, warte zapisania:**

1. **`SessionId` powstał w `conductor-api`, a `SagaInstruction.sessionId()` zostaje `String`** — i to nie
   jest niespójność. Tam jest to **klucz partycji Kafki**, czyli string z definicji brokera, a nie z
   naszej. Wszędzie, gdzie konsument *pyta o sesję* — czyli w `staging-api` — jest typ, bo metoda
   biorąca `String` zaprasza dowolny string. Same specyfikacje były tu rozjechane: 03 pokazuje
   `String`, 05 pokazuje `SessionId`.
2. **Brak metody zapisującej w kontrakcie jest asercją, nie komentarzem.** Test przechodzi po
   wszystkich metodach `IngestionRowsApi` i sprawdza, że żadna nie nazywa się jak zapis i żadna nie
   zwraca `void`. Dzięki temu „krawędź nie urośnie w pisanie do cudzej kolekcji" jest sprawdzane, a
   nie obiecywane.
3. **`findStalled` wymaga `$elemMatch`, i to jest pułapka warta nazwania.** Deadline siedzi w tablicy
   `steps`, więc zapytanie musi w nią sięgnąć: krok bez `finishedAt`, którego `deadline` już minął.
   Bez `$elemMatch` oba warunki mogłyby zostać spełnione przez **różne** elementy — zakończony krok
   wczesny i niezakończony późniejszy — i **każda zdrowa sesja wyglądałaby na zawieszoną**.
4. **Lista faz „w biegu" jest wyprowadzana z enuma**
   (`Arrays.stream(values()).filter(not(isTerminal))`), a nie wypisywana. Nowa faza nie może zostać
   pominięta w zapytaniu o zawieszone sesje.

**Zakres pomu conductora celowo niepełny:** `spring-boot-starter-webmvc` dochodzi z **S5**, a
`spring-kafka` z **S12** — wtedy, gdy moduł naprawdę nabywa te zdolności. Pom jako dokumentacja
modułu, reguła z CLAUDE.md.

**Luka w specyfikacji, znaleziona przy M1 i wpisana do jego DoD:** `RowFilter(statuses, resolved,
imported)` **nie wyraża listy „do przejrzenia"** — czyli wierszy zaimportowanych *oraz*
prowizorycznych, której wprost wymaga ekran sukcesu (specyfikacja 12 §5.3). Prowizoryczność jest
własnością rozstrzygnięcia, nie tych trzech pól, więc da się ją odczytać per wiersz
(`StagedRowView.isProvisional()`), ale nie stronicować. Czy filtr dostanie czwarte pole, czy conductor
zada inne pytanie — do rozstrzygnięcia w **U5**. Nie dopisałem go sam, bo sygnatura jest tym, co M1
definiuje.

**Czego S1 świadomie nie zrobiło:** zachowań, które należą do późniejszych zadań — filtra istotności
(S8), odpowiadania na decyzje (S9), TTL decyzji (S10). Encja niesie `DecisionRecord` z
`autoResolveAt` i metodami `isDue`/`autoResolvedBecause`, ale nikt ich jeszcze nie woła. Saga jako
czysta funkcja nad tą encją to **S2**.

### 2026-12-18 — saga jako czysta funkcja (S2)

Cały reaktor zielony: **2416 testów, 8:17 min**. Sam conductor: **748 testów w 1 s**, z czego 672 to
jedna tabela parametryzowana.

`IngestionSaga.next(session, reply, now) → NextAction` plus `start(session, rows, now)`. Sześć
odpowiedzi w `sealed NextAction`: `Dispatch`, `Ask`, `Finish`, `Compensate`, `Fail`, `Ignore`. Zero
repozytorium, zero Kafki, zero zegara w polu — saga decyduje, nie działa.

**Trzy rzeczy, które projekt zostawiał otwarte, a implementacja musiała rozstrzygnąć:**

1. **`start` bierze wiersze, wbrew dwuargumentowej sygnaturze ze specyfikacji.** `VALIDATE` jest
   jedyną komendą niosącą dane wierszowe — dalej podróżuje już tylko `sessionId` — więc `start`, który
   nie widzi wierszy, nie zbudowałby jedynej komendy, dla której istnieje.
2. **Identyfikatory są WYPROWADZANE, nie losowane**, i to jest poprawność, nie estetyka:
   `instructionId = {sessionId}:{step}:{occurrence}` jest **ten sam przy każdej próbie**, a
   `stepId = instructionId#{attempt}` — nowy dla każdej. Ponowienie więc *z definicji* używa tego samego
   `instructionId`, co jest warunkiem rozpoznania powtórki przez workera, a `occurrence` rozdziela dwa
   przebiegi RESOLVE, które są różnymi komendami, a nie ponowieniem jednej. Funkcja zostaje czysta.
3. **Próg istotności liczy się względem grup WCIĄŻ OTWARTYCH, nie całego wyciągu** — zmierzone na
   jedynym przykładzie specyfikacji z prawdziwymi liczbami. Osiem grup o udziałach
   .36/.17/.12/.09/.08/.04/.02/.01 ma dać **pięć** pytań, a daje je tylko wtedy, gdy 90 % bierze się z
   ich sumy (0,89), nie z 1,0. Przy liczeniu wobec całego wyciągu wychodziło **siedem**. To też
   użyteczniejszy odczyt: gdy darmowa drabina rozstrzygnęła już 80 % wartości, „90 % wyciągu" jest
   nieosiągalne i pytaniem zostałaby każda otwarta grupa. Ownerowi nadal raportujemy udział
   **bezwzględny**, więc „te siedem pytań obejmuje 61 % wyciągu" pozostaje prawdą (S16).

**Parametryzowany test musiał dostać trzeci wymiar.** DoD mówi `IngestionPhase.values()` ×
`StepStatus.values()`, ale sama ta para nie wyznacza decyzji — decyduje **krok**, którego odpowiedź
dotyczy. Stąd × `IngestionStep.values()` z pominięciem `PARSE`: **672 kombinacje**, żadna nie zwraca
null ani nie rzuca.

**`PARTIAL` nie jest zakończeniem i nie ma siódmej odpowiedzi.** Postęp importu wraca jako
`Ignore("progress on IMPORT, still running")` — krok dalej biegnie, saga nie ma czego decydować.
Dopisanie siódmego wariantu do `NextAction` kusiło, ale `Ignore` z nazwanym powodem mówi dokładnie
to samo, a sealed lista zostaje taka, jak w projekcie.

**Dwa pola dołożone do encji sesji:** `statementBalance` i `statementLastOperationDate`. Gałąź
kontroli salda ich potrzebuje, a napełni je parser dopiero po **S19**. Do tego czasu są null dla
każdego banku i ta gałąź jest osiągalna wyłącznie z testu — dlatego napisana teraz, a nie odkryta
później. Encja **nie ma setterów**: pola ustala builder przy tworzeniu sesji, bo to własność wgrania,
nie stan do mutowania.

**`MaterialityFilter` powstał tutaj**, choć formalnie należy do S8, bo bez niego gałąź `Ask` nie ma
czego zwrócić. S8 zostaje wyczerpująca tabela granic z §B: 89 wobec 90, 49 wobec 50, powód zapisany
per nieprzepytana grupa oraz zmierzony przypadek wyciągu kartowego. Jedna decyzja filtra warta
odnotowania: **grupa bez żadnej sugestii jest nadal warta pytania** — próg `askConfidenceFloor`
dotyczy *słabego zgadnięcia*, a brak zgadnięcia to inny przypadek: nikt nie wie, więc tylko owner
może powiedzieć, a istotna grupa nie ma prawa trafić po cichu do fallbacku.

**S13 ma teraz z czego powstać:** tabela przejść jest w kodzie i w 26 nazwanych testach, ale wciąż nie
ma jej jako dokumentu — to dokładnie to, o co chodzi w tamtym zadaniu.

### 2026-12-18 — transport kroku i start sesji (S3, S4, S7)

Cały reaktor zielony: **2450 testów, 8:22 min**. Conductor: **782 testy w ~2 s**.

- **S3** `StepDispatcher` + `InProcessStepDispatcher` + `KafkaStepDispatcher` + `StepTransportConfig`.
- **S4** `StartIngestionCommand` i jego handler: pre-flight, sha256, parsowanie w procesie, zapis sesji
  w fazie `PARSED`, wysłanie `ValidateRows`.
- **S7** domknięte przy okazji S4 — strażnik jednej aktywnej sesji to cztery linie w tym samym
  handlerze i nie dało się go sensownie odłożyć, bo kolejność sprawdzeń *jest* tu kontraktem.

**Kolejność czterech sprawdzeń w starcie to kontrakt, nie szczegół:**

1. **Pre-flight wobec cash flow** (`exists`, `skeletonOf` — jedyne dwie metody, jakie ten moduł woła z
   tamtego kontraktu). Nieznany albo zamknięty cash flow dostaje odpowiedź natychmiast i **sesja nie
   powstaje**: 404 zostawiające niedoszłą sesję jest gorsze niż samo 404.
2. **Idempotencja po treści** — te same bajty dla tego samego cash flow zwracają istniejącą sesję.
   Sprawdzane **przed** strażnikiem, bo ponowne wgranie tego samego pliku w trakcie jego sesji to
   podwójne kliknięcie, a nie konflikt. Odwrotna kolejność dawałaby 409 na podwójny klik.
3. **Jedna sesja w SETUP** (S7) — i tylko w SETUP. Gdy cash flow jest OPEN, każde wgranie dokłada do
   historii, której nikt nie wycofuje hurtem, więc nachodzące się sesje przestają być groźne. To
   fundament trybu ciągłego z S17.
4. **Parsowanie w procesie** — intake jest liściem bez Springa, więc nie ma rundy przez brokera dla
   czystej funkcji. Plik niebędący kanonicznym CSV rzuca; zły **wiersz** nie rzuca, tylko zwiększa
   licznik.

**Rekord kroku zapisywany PRZED wysłaniem komendy.** Awaria między jednym a drugim zostawia wtedy krok
bez odpowiedzi — czyli coś, co wznowi harmonogram odzysku (W3). Odwrotna kolejność gubi komendę bez
śladu.

**Dwie decyzje projektowe warte zapisania:**

- **`matchIfMissing` siedzi na implementacji LOKALNEJ, nigdy na zdalnej** — to jest cała lekcja, nie
  szczegół. Port ingestion, który ta rodzina zastępuje, miał ją na implementacji **HTTP** pod
  property, którego nic nie ustawiało, więc aplikacja tworzyła kategorie, wołając własne endpointy po
  loopbacku wewnątrz jednego JVM; każdy test integracyjny wyłączał to i podstawiał atrapę, i dlatego
  defekt przeżył tak długo. Sprawdzone `ApplicationContextRunner`-em na prawdziwym kontekście, bo
  asercja na obecność adnotacji nie dowodzi niczego — 28 adnotacji indeksu w tym repo nie tworzyło
  żadnego indeksu aż do F1.
- **Nieznana wartość property zostawia aplikację bez dyspozytora.** Cichy wybór którejkolwiek z dwóch
  implementacji znaczyłby, że wdrożenie nie robi tego, co mówi jego konfiguracja.

**`SessionIdGenerator` nie wyprowadza id z hasha pliku**, choć to zrobiłoby idempotencję strukturalną.
Byłoby jednak błędne: owner, który wycofał import i wgrywa ten sam plik ponownie, zasługuje na **nową**
sesję, a nie na wskrzeszenie tej, którą właśnie cofnął. Idempotencja jest wyszukaniem po hashu, bo
wyszukanie może wziąć pod uwagę fazę sesji — wyprowadzone id nie mogłoby.

**`KafkaStepDispatcher` powstał, ale celowo niekompletny:** publikuje komendę na topic kroku z kluczem
`sessionId`, czyta nazwy topiców ze stałych gniazd (zero nazwy topicu jako gołego stringa) — i **nie**
tworzy topiców, nie ustawia partycji ani retencji, nie podpina listenera odpowiedzi i nie kieruje
wiadomości trujących do DLQ. To są **S12** i **W4**; tutaj jest sama połowa wysyłająca, żeby dało się
dowieść działania przełącznika, zanim broker wejdzie do buildu.

**Pom conductora dostał `spring-kafka`** — moduł od teraz „mówi zdarzeniami". `spring-boot-starter-webmvc`
nadal czeka na **S5**, czyli na moment, w którym moduł naprawdę zyska endpointy.

**Atrapa `CashFlowModuleApi` w teście rzuca na siedmiu z dziewięciu metod**, zamiast je udawać.
Conductor woła dokładnie dwie; dopóki **T2** nie sprawdzi tego na poziomie wywołań, atrapa, która
krzyczy na pozostałych, jest najtańszym sposobem, żeby zauważyć, gdyby to przestało być prawdą.

### 2026-12-18 — odbiór odpowiedzi domyka pętlę (S6)

Cały reaktor zielony: **2468 testów, 8:25 min**. Conductor: **800 testów w ~2 s**.

`StepReplyHandler` (gniazdo w kontrakcie), `RecordStepReplyCommand` + handler (księgowanie),
`StepReplyListener` (@KafkaListener, tylko przy transporcie `kafka`). Od tego zadania **pętla jest
zamknięta**: saga wysyła → worker odpowiada → odpowiedź jest księgowana → saga decyduje dalej.

**Podział pracy, który jest całym powodem, dla którego saga jest czystą funkcją:** handler **pisze i
wysyła**, saga **decyduje**, i żadne z nich nie robi roboty drugiego. Czytając jedno, wiadomo co się
dzieje; czytając drugie — dlaczego.

**Trzy odpowiedzi muszą być nieszkodliwe, nie wyjątkowe**, bo broker redostarcza, a odzysk ściga się
ze spóźnioną odpowiedzią:

1. **Odpowiedź dla nieistniejącej sesji** — retencja ją usunęła albo nigdy jej nie było. Log i koniec:
   listener, który tu rzuci, **przestaje konsumować dla wszystkich**.
2. **Duplikat** — ten sam `instructionId`, krok już zamknięty.
3. **Odpowiedź na wyprzedzoną próbę** — `instructionId` jest z założenia ten sam przy ponowieniu, więc
   **tylko `stepId`** odróżnia odpowiedź drugiej próby od trzeciej. Stąd `isCurrentReply(stepId, instructionId)`
   na encji, a nie samo `isCurrentCommand`.

Wszystkie trzy rozpoznaje **saga** i zwraca `Ignore`, więc reguła mieszka w jednym miejscu, a handler
musi tylko nic nie zapisać, gdy to usłyszy.

**Jeden realny błąd projektowy, znaleziony przez test, nie przez czytanie kodu.**
`shouldRecordTheFailureAndKeepItAfterCompensating` wywaliło się na
`IllegalStateException: session is already FAILED and cannot become IMPORTING` — bo mój `phaseFor`
mapował kroki kompensujące na `IMPORTING`. **Strażnik fazy końcowej na encji miał rację:** sesja, którą
się wycofuje, nie ma prawa twierdzić, że znowu importuje. Kroki kompensujące **nie zmieniają fazy
wcale** — sesja zachowuje to, co osiągnęła (`FAILED` albo import, który cofa), a `COMPENSATED`
dostaje dopiero, gdy łańcuch się skończy. `phaseFor` zwraca teraz `Optional.empty()` dla tych trzech.

**Księgowanie wyniku to wyczerpujący switch po `StepOutcome`**, więc czternasty wynik nie przejdzie
bez decyzji, gdzie trafiają jego liczby. Pięć wyników mówi wprost, że nie zostawia na sesji nic —
zamiast przelecieć przez `default`.

**Rekord kroku znów przed wysłaniem**, tak jak w S4: awaria między zapisem a wysyłką zostawia krok bez
odpowiedzi, czyli coś wznawialnego przez W3. Odwrotna kolejność gubi komendę bez śladu.

**`SagaLoopClosesTest` — dowód, że części do siebie pasują.** Każdy kawałek ma własny test: saga
tabelą przejść, księgowanie testem komponentowym, transport kontekstem Springa. Ten jeden przechodzi
**całą drogę od pierwszej komendy do `IMPORTED`**, czego żadna liczba testów per kawałek nie pokaże.
Trzy scenariusze: AUTOPILOT bez jednego pytania (model **nigdy nie pytany**, bo darmowa drabina
rozstrzygnęła wszystko), częściowy import jako **wynik, nie porażka** (`failure` puste), oraz
zatrzymanie dokładnie na pytaniach i ani kroku dalej. Ta sama droga po prawdziwym brokerze to **T9** —
i tamto zadanie istnieje po to, żeby dowieść, że ten test nie kłamie.

**`StepReplyListener` celowo bez DLQ.** Wiadomość, której nie da się zdeserializować, nigdy nie dotrze
do tej metody, a obsługa tego to **W4** (`DefaultErrorHandler` + `<topic>.dlt`). Do tego czasu
nieparsowalna odpowiedź byłaby ponawiana przez kontener — czyli dokładnie to zachowanie, które ta
rodzina zastępuje. **W4 jest więc warunkiem wstępnym poważnego uruchomienia na Kafce**, a nie
ulepszeniem.

### 2026-12-19 — magazyn wierszy i tworzenie kategorii (M2, Z1)

Cały reaktor zielony: **2496 testów, 8:15 min**. Nowe moduły: staging **17 testów**, writer **11**.

- **M2** `ingestion-staging`: `IngestionRowEntity`, dwa indeksy złożone, TTL, repozytorium domenowe i
  Mongo, implementacja kontraktu R, `DataCleaner`.
- **Z1** `ingestion-cashflow-writer`: `ProvisionCategoriesService` + listener na gnieździe.

**Dokument na wiersz to nie preferencja, to warunek działania indeksu.** Mongo dopuszcza powtórzenia
wewnątrz tablicy jednego dokumentu, więc 402 wiersze osadzone w sesji **nigdy** nie dałyby się
uczynić unikalnymi — to ta sama lekcja, którą zapisano przy `CashFlow.findImported`. Dopiero dokument
na wiersz czyni `(cashFlowId, original.bankTransactionId)` prawdziwym indeksem.

**`CanonicalRow` zapisywany jako on sam**, a nie przepisywany pole po polu do `OriginalDocument`. Druga,
ręczna kopia tego mapowania to dokładnie sposób, w jaki `bankTransactionId` raz wrócił ze storage'u jako
null, podczas gdy druga ścieżka mapowania była kompletna. Siedemnaście pól, jedna ścieżka — i jedno
miejsce, w którym encja staje się typem kontraktu (`toView()`).

**Wiersze wygasają, rekord procesu nie.** To odwrotność układu, który zastępujemy, gdzie sesja ma TTL
24 h, a `ImportJobEntity` nie ma żadnego — czyli dane przeżywały zapis tego, co z nimi zrobiono.

**Z1 to defekt zapisany jako kod.** W module, który zastępujemy, tworzenie kategorii jest fazą wewnątrz
`start_import`, a jej porażkę łyka `catch (Exception) { log.warn; processed++; }` — po czym każdy wiersz
tej kategorii pada pojedynczo w fazie drugiej. **Jedna porażka raportowana jako N**, a job i tak kończy
`COMPLETED`, tylko z mniejszym licznikiem. Trzy reguły stąd, każda z własnym testem:

1. **Kolejność sprawdzana, zanim cokolwiek powstanie** (`plan.validated()`) — zły plan kosztuje zero,
   a nie pół drzewa kategorii.
2. **„Już istnieje" to nie porażka** — kategoria, którą owner zrobił wcześniej, jest kategorią, której
   import może użyć. Idzie do `existed`, krok nadal `SUCCEEDED`.
3. **Każda inna porażka zatrzymuje krok w tym miejscu** — zero dalszych `createCategory`, import się nie
   zaczyna, a `created` nazywa dokładnie to, co naprawdę powstało, bo na tym stoi kompensacja.

**`retryable` rozróżnia odmowę biznesową od zerwanego połączenia**, i pomyłka w którąkolwiek stronę
kosztuje coś realnego: ponawianie odmowy przepala budżet prób, a nieponawianie chwilowej usterki
kompensuje import, który by przeszedł. Kryterium: `BusinessException` ma `ErrorCode` i odmówi znowu —
wszystko inne jest warte kolejnej próby.

**Brakujący kanał odpowiedzi dorobiony: `StepReplyPublisher`** w kontrakcie, z dwiema implementacjami w
conductorze (ten sam property, `matchIfMissing` znów na lokalnej). **Implementacje muszą mieszkać przy
conductorze**, bo wywołanie księgowania znaczy znajomość conductora, a worker, który by go znał, byłby
krawędzią, której granice Mavena mają zapobiegać. Worker trzyma interfejs; conductor dostarcza bean.

**Pom writera nie ma `-data-mongodb` i to jest zdanie o module** — z komentarzem wprost w pomie, żeby
nikt tego nie „naprawił". Ten moduł niczego nie persystuje: zero kolekcji, zero encji, zero
`DataCleaner`, jak `vidulum-risk` i `vidulum-quotation`. Gdyby zaczął cokolwiek zapisywać, znaczyłoby
to, że przestał być pisarzem cudzego agregatu — stąd **T2** sprawdza tę nieobecność strukturalnie.

**Pom stagingu też niepełny świadomie:** `cashflow-api`, `user-financial-profile-api` i `spring-kafka`
dochodzą z **M3**, czyli gdy walidacja zacznie pytać o okno importu, statusy miesięcy i konta własne, a
moduł zacznie odpowiadać na komendy sagi.

**Filtr wierszy: status idzie do bazy, dwie flagi stosowane po.** Nie przeoczenie — `resolved` i
`imported` są domyślnie „obojętne", więc w typowym przypadku nie ma czego stosować, a gdy jest,
alternatywą jest zapytanie na kombinację. Stronicowanie zostaje uczciwe, bo to **status** zwęża 402
wiersze do 381 i to jego obsługuje indeks.

### 2026-12-19 — walidacja i import, czyli pierwszy przepływ na prawdziwych danych (M3, Z2)

Cały reaktor zielony: **2537 testów, 8:29 min**. Staging **43 testy**, writer **25**.

**Trzy pytania zewnętrzne na 402 wiersze, nie 1 206** — i to jest pomiar, dla którego ta rodzina w
ogóle powstaje. Okno importu, już zaimportowane transakcje i statusy miesięcy pytane **raz na batch** i
podane czystemu `RowValidator`-owi. Test liczy wywołania i pilnuje, że liczba pytań **nie rośnie z
liczbą wierszy**.

**Czwarte pytanie musiało się przenieść, i to jest poprawka do specyfikacji 05.**
`UserFinancialProfileApi.list()` **nie bierze ownera** — odpowiada temu, kto trzyma JWT. Listener Kafki
nie trzyma żadnego, więc zapytany stamtąd odpowiedziałby dla nikogo albo, gorzej, dla tego, do kogo
wątek ostatnio należał. Konta własne pyta więc conductor — w żądaniu, które zaczyna sesję, czyli w
jedynym miejscu całego przepływu, gdzie ktoś jest — i jadą w `ValidateRows`. Staging **nie ma**
`user-financial-profile-api` w pomie, wbrew temu, co wymienia specyfikacja.

**Kolejność sprawdzeń zamrożona testem**, bo data potrafi złamać dwie reguły naraz, a to, którą
zgłosimy, decyduje o `ErrorCode`, jakim odpowie endpoint:

```
1. duplikat        → DUPLICATE + id ISTNIEJĄCEGO cash change
2. okno importu    → REJECTED, kodem cashflow
3. status miesiąca → REJECTED  [TYLKO gdy 2 przeszło, i tylko gdy cash flow jest OPEN]
4. przelew własny  → selfTransfer
5. grupa           → GroupKey.of(row, selfTransfer)
```

Punkt 3 tylko po przejściu 2, żeby jedna zła data dała **jeden** komunikat — reguła surowsza nie ma nic
do powiedzenia o dacie, którą okno już odrzuciło. I tylko gdy cash flow jest OPEN: w SETUP miesiące
historyczne są dopiero zapełniane, więc ich status prognozy nie decyduje o wpuszczeniu wiersza.

**Grupy liczone tylko z wierszy ważnych.** Duplikat już jest w cash flow, a odrzut nigdy nie wejdzie —
wliczanie ich do sumy grupy kazałoby filtrowi istotności ważyć pieniądze, których nie ma w grze, a to
właśnie filtr decyduje, o które grupy pytamy ownera.

**Jedno konto zapisane na trzy sposoby i wszystkie trzy to ono** — 26-cyfrowy NRB, to samo zacytowane
przez eksport z arkusza, i 28-znakowy IBAN. Porównanie po literach i cyfrach, z prefiksem kraju
zdejmowanym, gdy niesie go tylko jedna strona; ta sama normalizacja, którą
`CashFlowSkeletonView.isSameAccount` robi dla rachunku wyciągu.

**Z2: trzy świadome powtórzenia starego kodu, każde z własnym testem** — skala `Money` nietknięta
(`1234.50`, nie `1234.5`), **`dueDate == paidDate`** (wyciąg nie zna terminu płatności, a wymyślenie go
byłoby wymyśleniem danych) oraz `bankTransactionId`, który — jak mówi komentarz w starym handlerze —
„był dostępny cały czas i po prostu nigdy nie przekraczał granicy".

**Jeden wiersz, który padł, to jeden wiersz** — pętla leci dalej, a `failed` niepuste daje `PARTIAL`,
czyli sesję `PARTIALLY_IMPORTED`: wynik, który owner może doatestować, a nie powód do cofania 380
dobrych wierszy. **Odmowa całego importu to co innego:** `CASHFLOW_CLOSED` czytane z `ErrorCode` kończy
krok jako `REJECTED` natychmiast — 381 prób przeciwko cash flow, który odmówił pierwszej, to czysta
strata.

**Postęp wreszcie ma konsumenta.** Stary moduł emituje `ImportProgressEvent` co dziesięć transakcji na
topic **bez ani jednego konsumenta w reaktorze**; tutaj co `progressEvery` wierszy powstaje
`StepReply(PARTIAL)`, które conductor księguje na sesji — czyli to, co renderuje ekran.

**Data wiersza to UTC-północ, nie strefa serwera.** Wiersz kanoniczny niesie `LocalDate` i nic więcej,
więc każda strefa wybrana tutaj jest wymysłem — a wymyślenie strefy **serwera** to dokładnie sposób, w
jaki jeden CSV dawał inne dane per wdrożenie, przesuwając transakcję do innego miesiąca przy granicy.
Która z dwóch dat rządzi miesiącem, rozstrzyga **M9**.

**Co zostało M4:** pomiar na pliku złotym (38 grup) i asercje bezwzględne. Agregacja, próbki ograniczone
do trzech i `valueShare` sumujący się do 1 są już zrobione, bo bez nich `RowsValidated` nie miałby czym
wypełnić swojego najważniejszego pola.

### 2026-12-19 — drzwi do ingestion v2 (S5)

Cały reaktor zielony: **2554 testy, 8:28 min**. Conductor: **818 testów**.

Trzy endpointy pod `/api/v2/ingestion`: `POST` (202 + `sessionId`), `GET /{sessionId}` (cały stan
procesu), `GET ?cashFlowId=` (lista). Plus `IngestionDto` z siedmioma rekordami, dwa zapytania CQRS i
`IngestionSessionNotFoundException`.

**Dwa żądania zamiast siedmiu, i jedno z nich to GET.** Stary moduł wymaga siedmiu wywołań w ustalonej
kolejności, każde o innym kształcie odpowiedzi, a przeglądarka musi wiedzieć, którą z trzech dróg
wybrać. Tutaj proces zna własną kolejność, a ekran renderuje `phase`.

**404, nie 403, dla cudzej sesji** — ta sama konwencja co `/exchange-connection`. 403 potwierdziłoby,
że sesja istnieje, a to odpowiedź, do której nikt pytający o cudzy wyciąg nie ma prawa. Dlatego
„nie ma" i „nie twoja" to **jeden wyjątek**, nie dwa: inaczej kod statusu rozróżniałby je za nas.
Lista działa inaczej i to też jest decyzja: cudzy cash flow zwraca **pustą listę**, bo lista nie jest
zasobem, którego można komuś odmówić.

**Właścicielstwo jest częścią pytania, nie kontrolą po fakcie.** `GetIngestionSessionQuery` niesie
`askedBy`, a filtrowanie po właścicielu siedzi w handlerze — handler, który zwracałby sesję i zostawiał
porównanie kontrolerowi, byłby o jedno zapomniane porównanie od wycieku cudzego wyciągu.

**202, bo praca się jeszcze nie wydarzyła.** Import jedzie poza żądaniem, więc owner może zamknąć kartę
i wrócić do sesji z listy. Test sprawdza jedno i drugie: faza to `PARSED`, a pierwsza komenda jest
**wysłana**, nie zakończona. Stary `start_import` robi odwrotnie — import w wątku żądania.

**Plik przychodzi bajtami i conductor parsuje go w procesie** — celowo **nie** woła adaptera po plik.
Ta aplikacja już raz tworzyła kategorie, wołając własne endpointy po loopbacku wewnątrz jednego JVM, i
to jest nazwana pułapka. UI ma plik albo z transformacji, którą właśnie uruchomił, albo z publicznego
`GET /api/v1/bank-data-adapter/{id}/download`.

**Prefiks `/api/v2` nie kosztował nic** — potwierdzone pomiarem jeszcze w K3: zero kolizji w repo,
`anyRequest().authenticated()` chroni go bez zmiany w `SecurityConfiguration`, CORS zarejestrowany na
`/**`, `ErrorHttpHandler` globalny. Każdy `BusinessException` rzucony przez te endpointy mapuje się sam,
bez jednej linii w shared-kernelu.

**Sesja jest zasobem**, więc `/{sessionId}`, a nie zagnieżdżenie pod cash flow: id jest globalnie
unikalne, a pięć poziomów ścieżki to właśnie to, co czyni adresy v1 trudnymi do zapamiętania. Konwencja
`cf={id}` zostaje w v1.

**Czego S5 nie zrobiło, świadomie:** `POST /decisions` (**S9**), `/balance` (**S18**), `/compensate`
(**W2**), `/abandon` (**S15**), `GET /rows` (**S11**). Trzy endpointy, nie siedem. Konsekwencja warta
zapisania: **odrzuty per wiersz są dziś w odpowiedzi kroku, nie w widoku sesji** — ekran sukcesu
potrzebuje ich przez `GET /rows`, czyli przez S11.

**Nadal nie działa w aplikacji.** `vidulum-app/pom.xml` wciąż nie wymienia ani jednego modułu rodziny,
więc endpointy nie istnieją w uruchomionym procesie. To jest **T11**, które S5 właśnie odblokowało — i
od tego momentu jest to ostatnia rzecz dzieląca ten kod od pierwszego prawdziwego wgrania pliku.

### 2026-12-20 — saga dostaje własne słowo (refaktor nazw, bez nowego zadania)

Rodzina zielona: **1037 testów, 17 s** (`clean test -f vidulum-app-ingestion/pom.xml`). Żadne
zadanie nie zmieniło statusu — to porządkowanie nazw w tym, co już stoi.

**`StepCommand` → `SagaInstruction`, a dwanaście rekordów straciło sufiks `Command`.** Powód jest
policzalny: `Command` z `shared.cqrs` jest w **181 plikach**, więc typ `StepCommand` stojący obok
`RecordStepReplyCommand` kazał czytelnikowi rozróżniać dwie zupełnie różne mechaniki po przedrostku.
Teraz gramatyka niesie to, co musiałby nieść sufiks: `ValidateRows → RowsValidated`,
`ProvisionCategories → CategoriesProvisioned`, `ConfirmBalance → BalanceConfirmed`.

Rozpoznanie u innych (zapisane w `00-index.md`) pokazało, że **nikt nie rozwiązał tego sufiksem, bo
nikt nie miał dwóch `Command`-ów naraz**: Eventuate Tram nie ma CQRS-owego `Command`, MassTransit
odpowiada „maszyna stanów ma tylko zdarzenia", a Temporal zmienił słownik i mówi *activities*. To
ostatnie podejście zostało wzięte: zmienić słowo, nie kwalifikować kolizję.

**Pakiety: polecenie mieszka razem ze swoim gniazdem.** `api/saga/validate_rows/` trzyma
`ValidateRows` i `ValidateRowsHandler` — ten sam układ co `cashflow/app/commands/<use case>/`.
Wcześniej dwanaście poleceń leżało w jednym `api/command/`, a dwanaście gniazd w `api/handler/`, więc
żeby zobaczyć jeden krok, trzeba było otworzyć dwa katalogi.

**`SagaInstructionHandler` — marker gniazd, bez ani jednej metody.** Dwanaście gniazd rozszerzało goły
`ModuleEventHandler`, czyli ten sam marker co `TradeConfirmedHandler` w tradingu — więc „do czego saga
wysyła pracę" nie dało się zapytać inaczej niż przez nazwę pakietu. Dwie rzeczy, które to naprawiło:

- **`StepReplyHandler` go celowo nie nosi.** Dwanaście gniazd to workerzy przyjmujący polecenia, a
  tamto jeden conductor przyjmujący odpowiedzi — **strzałka leci w drugą stronę**. Jeden marker nad
  obojgiem zatarłby kierunek, czyli jedyną rzecz, którą marker miał tu powiedzieć.
- **Test kontraktowy pytał nieprecyzyjnie i od razu to pokazał.** `handlers()` zbierało podtypy
  `ModuleEventHandler` i złapało sam marker, przez co trzy asercje upadły na „SagaInstructionHandler
  nie deklaruje TOPIC". Poprawka nie polegała na dopisaniu wyjątku z nazwą: gniazdo to typ, który
  **ma co odpowiadać**, więc filtr brzmi `getDeclaredMethods().length > 0`. Marker nie deklaruje
  metody — to właśnie czyni go markerem.

Doszedł `everyInstructionSocketCarriesTheSagaMarkerAndTheReplySocketDoesNot` (stąd 54 → 55 testów w
`conductor-api`): każde gniazdo odpowiadające na `SagaInstruction` musi nosić marker, a
`StepReplyHandler` musi go **nie** nosić. Bez tej drugiej połowy trzynaste gniazdo dałoby się dodać
bez powiedzenia, w którą stronę patrzy.

**Czego rename nie wolno było zrobić hurtem.** Zamiana identyfikatora `command` → `instruction` w
całej rodzinie weszła w trzy miejsca, w których „command" znaczyło CQRS, i trzeba było ją cofnąć:
proza o `CommandGateway` w `StepReplyListener`, zdanie „A CQRS command" w `StartIngestionCommand`
i `RecordStepReplyCommand`, oraz **parametry handlerów CQRS** (`handle(StartIngestionCommand command)`).
Te ostatnie są istotą rozróżnienia — gdyby zostały jako `instruction`, refaktor skasowałby dokładnie
tę granicę, dla której go zrobiono.

### 2026-12-20 — saga oddaje budowanie poleceń i pytania o sesję (refaktor, bez nowego zadania)

Rodzina zielona: **1054 testy, 16 s**. Conductor 825 → **842** (nowy `SagaInstructionsTest`). Żadne
zadanie nie zmieniło statusu.

`IngestionSaga` miała 656 linii, ale 47% z tego to dokumentacja, więc „plik jest duży" nie było
argumentem. Pomiar, który nim był: **trzy wyczerpujące `switch` po `IngestionStep` w jednej klasie**,
odpowiadające na trzy różne pytania — co dalej (`afterSuccess`), jak wygląda ładunek
(`instructionFor`), czy da się odtworzyć z sesji (`rebuildableFromTheSession`). Trzy osie zmian.

**`SagaInstructions` zabiera dwie z trzech** (209 linii, 109 kodu). Widoczna konsekwencja: saga nie
importuje już **ani jednego z dwunastu rekordów poleceń** — tylko `SagaInstruction`. Importów 48 → 28,
switchy po `IngestionStep` 3 → 1. Dodanie pola do polecenia dotyka teraz jednego pliku.

**Cztery projekcje wróciły na `IngestionSessionEntity`** — `unresolvedGroupKeys()`, `settledGroups()`,
`importedCashChangeIds()`, `resolvePass()`. Były statykami biorącymi sesję jako jedyny argument i nie
czytającymi niczego poza jej własnymi listami: podręcznikowa *feature envy*, przy ośmiu takich
metodach-pytaniach już na encji. `resolvePass()` musiał tam trafić niezależnie, bo **czytają go obie
strony** — saga, żeby wiedzieć, czy model dostał swoją kolej, i fabryka, bo numer przebiegu wchodzi w
id polecenia.

**Czego nie zrobiono i dlaczego.** Podział na trzynaście klas „krok = klasa", do którego prowadzi
naiwne czytanie OCP, został odrzucony pomiarem: `IngestionStep` to **enum**, są po nim cztery
wyczerpujące switche w module, a `StepProtocolContractTest` iteruje `values()` — czternasty krok **ma**
wysypać kompilację w czterech miejscach. Polimorfizm zamienia cztery błędy kompilacji na cztery po
cichu niezarejestrowane klasy, czyli dokładnie w trzy równoległe maszyny stanów modułu, który to
zastępuje. Dodatkowo `forStep` rzuca dla VALIDATE, LEARN i PARSE (niosą dane, których sesja nie
trzyma) — pod hierarchią `StepHandler` to byłby *refused bequest*, naruszenie LSP. Jawny predykat
sprawdzany w miejscu wywołania jest ściśle lepszy.

**Nowy test pilnuje ryzyka, które wytworzył sam podział.** `forStep` i `rebuildableFromTheSession` to
dwa switche po jednym enumie, które **muszą się zgadzać**; dopóki stały obok swojego jedynego
wywołania, rozjechanie było mało prawdopodobne, teraz **rozjechanie się kompiluje** i wychodzi jako
`IllegalArgumentException` przy ponowieniu, czyli na produkcji. `SagaInstructionsTest` przechodzi
`IngestionStep.values()` i żąda zgodności w obie strony.

**I ten test od razu coś znalazł.** Pierwsze uruchomienie padło na CONFIRM_BALANCE: predykat mówi
„odtwarzalne", ale `ConfirmBalance` odrzuca puste `asOf`, więc krok jest odtwarzalny **tylko na sesji,
która niesie saldo wyciągu** — bo tylko taka go w ogóle wysłała (`statementCarriesBalance()`). To jest
druga połowa niezmiennika, której sam predykat nie mówi; fixture ją teraz ustawia i javadoc testu
tłumaczy czemu.

**Koszt nazwany, nie ukryty:** cztery metody doszły na klasę z `@Document` i `@Version`. Jeśli ktoś
kiedyś zechce sagę wolną od adnotacji Mongo, ta migracja jest o cztery metody większa. Przy braku
użytkowników produkcyjnych i braku migracji w tym repo to tania opcja do wykupienia później.

**Co zostało z analizy na potem:** `StepFailurePolicy` (razem z K13, bo wtedy nastawy i tak wychodzą
na zewnątrz), `phaseFor` z `RecordStepReplyCommandHandler` do sagi — **nie** na enum, bo
`IngestionStep` siedzi w `conductor-api`, a `IngestionPhase` w `domain`, więc `step.phase()`
otworzyłoby krawędź kontrakt → implementacja. Dalej `ReplyRelevance` i `StepIds`.

### 2026-12-20 — wejście filtra wraca do filtra, a warstwa 3 okazała się dwiema (refaktor)

Rodzina zielona: **1060 testów, 16 s**. Conductor 842 → **848**. Żadne zadanie nie zmieniło statusu.

**`openGroupRecordsOf` wyszło z sagi do `policy/OpenGroupRecords`.** 23 linie, druga najdłuższa metoda
w klasie, z jednym wywołaniem i jednym celem: podać coś `MaterialityFilter`. To nie był helper sagi,
tylko **kształt wejścia filtra** napisany po stronie wołającego. Gorzej — jego druga gałąź jest
decyzją, nie konwersją: *„sesja, która nie zapisała jeszcze swoich grup, i tak musi dać się zapytać"*
rozstrzyga, **co filtr w ogóle zobaczy**, a plik filtra nie wspominał o tym słowem. Żeby ustalić, kiedy
ta gałąź w ogóle strzela, trzeba było przeczytać `RecordStepReplyCommandHandler` i zobaczyć, że
`saga.next()` leci **przed** `absorb()`. To, że wymagało to trzeciego pliku, było całym argumentem.

Bierze `session.getGroups()`, nie sesję — inaczej niż zapowiadałem w analizie. Przeciążenie
`apply(session, open, now)` byłoby ładniejsze w wywołaniu, ale wpuściłoby `IngestionSessionEntity`
(`@Document`, `@Version`) do `policy/`, które dziś o Mongo nie wie nic. Jeden argument więcej w zamian
za pakiet bez perzystencji.

Nowy `OpenGroupRecordsTest` (6 testów) pokrywa **obie** gałęzie. Dopóki to była prywatna statyka,
gałąź awaryjna nie odpalała w żadnym teście — sesje w testach sagi zawsze miały zapisane grupy.

**Warstwa 3 rozpadła się na dwie.** Sekcja „which step comes next?" trzymała 163 linie i dwa tematy:
porażkę (`afterFailure`, `retry`, `compensate`, `carryOnWithoutTheModel` — czyta `maxAttempts`, nie wie
nic o kolejności) i sukces (`afterSuccess` i dalej — **jest** kolejnością, nie patrzy na numer próby).
`next()` już je rozróżniał (`FAILED` i `SUCCEEDED` idą do innych metod), więc jeden nagłówek nad obiema
przeczył wejściu do klasy. Teraz są cztery warstwy, javadoc klasy mówi to samo co sekcje, a
`StepFailurePolicy` przy K13 będzie **przeniesieniem**, nie szukaniem granicy pod presją.

**Znalezisko przy okazji, dopisane do S8:** `MaterialityFilter` czyta `group.suggestion()` w dwóch
miejscach, a `GroupRecord.suggestion` **nie wypełnia nikt** — trzy miejsca konstrukcji podają `null`,
`resolvedWith` przepisuje to dalej, `absorb` ma `case GroupsClassified ignored -> { }`, żaden test go
nie ustawia. Nie defekt, bo workerów jest 3 z 12 i CLASSIFY nie ma kto obsłużyć; ale gdy L1 powstanie,
próg pewności 50 nie odsieje niczego, a cicha ścieżka „rozstrzygnij z podpowiedzi AI" nie wykona się
nigdy. **Pole czytane przez politykę i wypełniane przez nikogo jest dokładnie tym, co ukrywa podział
na dwa pakiety** — i dlatego wyszło przy przenosinach, a nie przy czytaniu któregokolwiek z plików
osobno.

**Czego nadal nie zrobiono, świadomie:** `ReplyRelevance` (56 linii, które tłumaczą cztery zwyczajne
sytuacje z brokerem — przeniesione, przestają być widoczne tam, gdzie czyta się `next()`) i `StepIds`
(10 linii delegatów). Oba czekają na powód mocniejszy niż statystyka.

### 2026-12-20 — javadoc dogonił kod, i jeden link był zepsuty, nie tylko nieaktualny

Po czterech przenosinach w jednym dniu opis `IngestionSaga` mówił o układzie, którego już nie ma.

**Wiszący `{@link}`.** `retry()` linkowało do `{@link #rebuildableFromTheSession}` — metody, która
wyszła do `SagaInstructions`. **Javadoc nie jest generowany w buildzie, więc nic tego nie zgłaszało.**
Sprawdzone narzędziem, nie okiem: `javac -Xdoclint:reference,syntax` nad źródłami modułu. Przy okazji
wypadły dwa inne wiszące odniesienia, też po wcześniejszych zmianach nazw w tej sesji:
`DomainIngestionSessionRepository` linkował do `findActiveFor` (dziś `activeSessionIdFor`), a
`IngestionDto` miał `@param rejectedRows` na komponencie, **którego ten rekord nigdy nie miał** — treść
była dobra, więc została akapitem mówiącym, że odrzutów per wiersz tu celowo nie ma i ekran dostaje je
przez `GET /rows` (**S11**), zamiast udawać parametr.

**Brakowało mapy współpracowników.** Javadoc mówił, czego saga nie ma („no repository, no Kafka, no
clock"), a nie mówił, o co pyta innych — podczas gdy w kodzie stoi już `SagaInstructions.forStep(...)`
i `OpenGroupRecords.of(...)`. Doszła sekcja z trzema pozycjami, każda z własnym powodem do zmiany.

**`afterSuccess` opisywał nieprawdę.** „Every arm is one line, and the ones that are not — RESOLVE,
MARK_IMPORTED, UNIMPORT" — po wyjęciu fabryki ramię IMPORT skróciło się do jednej linii i **jedynym
dłuższym jest UNIMPORT**. Dwa twierdzenia były zlepione w jedno: dwanaście z trzynastu ramion to jedna
linia, a **trzy** oddają sterowanie nazwanej metodzie — i to są dokładnie te, gdzie odpowiedź od
czegoś zależy.

**Tablica też się rozjechała.** Cztery tytuły zadań mówiły „komenda" o poleceniu sagi — czyli dokładnie
tym słowem, które przestało je oznaczać: **K8**, **S12**, **M6**, **W4**, plus 21 wystąpień w opisach.
Tytuły są etykietami węzłów w grafie, więc graf przerysował się razem z nimi. Zależności **nie zmieniły
się ani razu** — cztery przenosiny wewnątrz jednego modułu nie ruszyły kolejności prac.

Do DoD dopisane: **K8** (marker gniazd i konwencja nazw), **K10** (nowy test kontraktowy i czemu
`handlers()` pytało nieprecyzyjnie), **S2** (co z sagi wyszło, 656 → 497 linii, i czego świadomie nie
zrobiono), **L1** (druga strona znaleziska o `suggestion`, pierwsza jest w **S8**), **T2** (reguła
gniazd dostaje precyzyjniejszy haczyk).

### 2026-12-20 — transport kafkowy: trzynaście topiców i klucz, który dziś nic nie robi (S12)

Rodzina zielona: **1080 testów, 14 s**. Conductor 848 → **868** (`KafkaStepDispatcherTest`,
`IngestionKafkaConfigTest`). S12 zrobione, czym **odblokowane jest T1**, a za nim jedenaście zadań — w
tym **T11**, ostatnia rzecz dzieląca ten kod od pierwszego prawdziwego wgrania pliku.

**Dwa błędy złapane przed brokerem, oba przez sprawdzenie zamiast założenia.**

Pierwszy: topici zwracane jako `List<NewTopic>`. `KafkaAdmin` zbiera beany przypisywalne do `NewTopic`
albo do `KafkaAdmin.NewTopics` — lista nie pasuje do żadnego i **zostałaby po cichu pominięta**. Przy
`KAFKA_AUTO_CREATE_TOPICS_ENABLE: 'false'` znaczy to trzynaście nieistniejących topiców, a pierwszym
objawem byłby timeout producenta. Wyłapane przez `javap` na jarze spring-kafka, bo javadoc
`KafkaAdminConfig` w shared-kernelu ostrzega dokładnie przed tym kształtem awarii — i miał rację.

Drugi: `@KafkaListener` na gniazdach nie miał żadnej bramki, więc w trybie in-process kontener i tak
by się rejestrował i szukał nieistniejącej fabryki. Rozwiązania, które **nie** działają, warto zapisać,
bo są pierwsze pod ręką: `@ConditionalOnProperty` na listenerze zabiera bean, którego dyspozytor
in-process potrzebuje (rozwiązuje gniazdo po typie), a pominięcie fabryki wysypuje start niezależnie od
tego, czy kontener wystartuje. Działa trzecia droga: **fabryki bezwarunkowe** (konstrukcja
`ConsumerFactory` nie dotyka brokera) plus `autoStartup` sterowane jednym tekstowym stałą
`SagaInstructionHandler.ACTIVE_ON_KAFKA` — drugi pożytek z markera dodanego tego samego dnia.

**Klucz `sessionId` jest asertowany właśnie dlatego, że dziś nic nie robi.** Każdy topic ma jedną
partycję, jak wszystkie w tym repozytorium, więc brak klucza nie zmieniłby niczego — aż do dnia, w
którym ktoś podniesie liczbę partycji. Wtedy zmieniłby wszystko, po cichu i tylko dla sesji, która
trafi na rebalans. `KafkaStepDispatcherTest` sprawdza klucz dla **wszystkich dwunastu** kroków i
porównuje go z `instruction.sessionId()`, nie ze stałą w teście — pierwsza wersja porównywała ze stałą
i padła na współdzielonym fixturze, co było podpowiedzią, że asercja była napisana o jedną rzecz za
daleko.

**Fabryki kontenerów deklaruje ten, kto subskrybuje.** Conductor nazywa topic i fabrykę (stałe w
kontrakcie), ale konfigurację — typ na topicu, `groupId`, współbieżność — pisze worker: staging jedną,
cashflow-writer dwie. Conductor trzymający dwanaście fabryk byłby tą jedyną krawędzią, dla której
istnieje wiring przez `ObjectProvider`, i nie przeżyłby rozdzielenia workerów na osobne obrazy.

**Typy nazwane po stronie konsumenta, nagłówki wyłączone.** `JsonSerializer.ADD_TYPE_INFO_HEADERS` na
`false` i `new JsonDeserializer<>(X.class, false)` — jeden topic niesie jeden typ, więc nagłówek
`__TypeId__` kupowałby tylko zależność deserializera od tego, że pakiety producenta są zaufane. To ta
sama zasada co przy `TransactionClassification`: przez granicę tekstową przechodzi słownictwo, nie typ.

**Czego S12 nie zrobiło:** DoD „ten sam przepływ na obu transportach" **przeniesione do T9**, bo dowód
wymaga brokera, a conductor nie ma Testcontainers. Kolejność jest wymuszona: T1 czeka na S12, więc test
nie mógł powstać wcześniej niż to, co testuje. Nadal nie ma też DLQ (**W4**) ani retencji topiców
(**K13**, gdzie dopisane są dwa nowe klucze: `partitions` i `replicas`).

### 2026-12-26 — moduł testów integracyjnych, i trzy rzeczy, które wyszły dopiero z uruchomienia (T1)

**Cały reaktor zielony: 33 moduły, 11:04 min, zero niepowodzeń** — w tym `vidulum-cashflow-tests`
(5:18) i `vidulum-app` (1:54), czyli te, których dotknęła zmiana poma opisana niżej.
`vidulum-ingestion-tests`: **6 testów, 11 s**. T1 zrobione, **jedenaście zadań odblokowanych**.

Moduł stoi na poziomie roota, obok `vidulum-cashflow-tests`, i to jest cały powód jego istnienia: test
przepływu potrzebuje *działającego* cash flow, czyli implementacji, a workerzy zależą wyłącznie od
kontraktów — i to jest ta własność, która czyni ich wymienialnymi. Zawartość: `IngestionTestApplication`,
baza z kontenerami, trzech aktorów HTTP, atrapa klasyfikatora, zegar na **2026-01-15**.

**Trzy rzeczy wyszły dopiero z uruchomienia. Kompilacja przechodziła przy każdej z nich.**

**① Nikt nie konstruował `CanonicalCsvParser`.** `ingestion-intake` jest celowo bez Springa, więc parser
nie ma adnotacji — a pierwszy prawdziwy kontekst nad tą rodziną padł na `StartIngestionCommandHandler`
z „no qualifying bean". Testy komponentowe rodziny tego nie widziały, bo budują parser ręcznie, i tak
właśnie powinien robić test komponentowy. Powstał `IngestionConductorConfig` z dwoma beanami: parserem
i sagą — ta druga przeniesiona ze `StepTransportConfig`, której nazwa przestała o niej mówić prawdę.
**To samo wysypałoby T11**, jedno zadanie później.

**② `vidulum-cashflow` ciągnął spring-ai, nie używając go ani razu.** Zależność w tym module poszła
świadomie na *kontrakt* kategoryzacji, żeby spring-ai nie wszedł — i kontekst padł na
„OpenAI API key must be set", bo `OpenAiAudioSpeechModel` próbował się zbudować. Pomiar:
`vidulum-cashflow/pom.xml` deklarował oba startery i **nie importował z nich ani jednej klasy**.
Usunięte. Wszyscy czterej faktyczni użytkownicy (`vidulum-app`, `bank-data-adapter`,
`bank-data-ai-categorization`, `vidulum-cashflow-tests`) deklarują je u siebie, więc nikt nie liczył na
przechodniość — potwierdzone pełnym reaktorem. Przy okazji poprawione zdanie w CLAUDE.md, że
`bank-data-ai-categorization` to **jedyny** moduł ze spring-ai: deklarowało go sześć pomów, a używają
cztery. `bank-data-ingestion` ma tę samą nieużywaną zależność i **nadal ją ma** — nie dotyczy T1.

**③ In-process znaczy synchronicznie, i to nie jest szczegół.** Pierwszy przebieg testu bazy dał **500**
zamiast 202. Łańcuch to `dispatch → metoda workera → publikacja odpowiedzi → handler → saga → dispatch`,
wszystko na wątku żądania, więc **cała saga wykonuje się wewnątrz POST-a**, a lokalny dyspozytor głośno
odmawia przy braku workera („nothing answers RESOLVE in this process"). Ten wyjątek wrócił jako
odpowiedź HTTP. Obie połowy są poprawne i żadnej nie wolno zmieniać: głośna odmowa bije ciche gubienie
wiadomości, a dziewięciu z dwunastu workerów naprawdę jeszcze nie ma.

Wniosek jest inny i siedzi teraz w javadocu bazy: **obietnica „202, praca wydarzy się później" jest
prawdziwa wyłącznie na transporcie kafkowym**, gdzie dispatch to publikacja i nic więcej. Dlatego test
bazy jedzie na Kafce — i przy okazji sprawdza wiring z **S12** naprawdę: topici utworzone, producent
skonfigurowany, listener odpowiedzi podpięty, instrukcja RESOLVE leży na swoim topicu i czeka na
workera, dokładnie tak jak projekt mówi, że ma czekać do czasu **W3**.

**Decyzje, których spec 09 nie przesądzała:**

- **Fixture czytane tam, gdzie są** (`../vidulum-cashflow-tests/.../canonical`), bo `GoldenCanonicalFileTest`
  w intake już tak robi. 300 KB CSV w dwóch miejscach to 300 KB, które mogą się rozjechać — jeden wyciąg
  zregenerowany, drugi nie, i dwa moduły mówią co innego o „tym samym" fixturze
- **Zegar tylko stały.** `MutableClock` i wybór profilem to **T12**; granica zadania została tam, gdzie ją
  ma tablica, z uzasadnieniem w javadocu
- **Atrapy auth skopiowane, nie współdzielone** — `cashflow-tests` i `wealth-tests` mają własne
  `InMemoryAuthenticatableUserRepository`, bo `DomainUserRepository` siedzi w `vidulum-app`. Test-jar
  między dwoma modułami testowymi byłby dziwniejszym sprzężeniem niż czterdzieści powtórzonych linii
- **Puste moduły wymienione w pomie** (`classification`, `category-resolution`) mimo zera klas: aplikacja
  testowa skanuje `com.multi.vidulum`, więc dzień, w którym któryś dostanie listenera, wiąże go tutaj sam.
  Pominięcie ich znaczyłoby przepływ cicho jadący bez kroku, który miał ćwiczyć

**Adresy endpointów jako stałe, i dlaczego z testem.** Trzej aktorzy mieli URL-e jako literały;
poszły do `Endpoints` — kopia, nie import, bo ścieżki stoją na `@RequestMapping` w **trzech różnych
artefaktach**, a dwa z nich (`/cash-flow`, `/cash-flow-forecast`) nie należą do tej rodziny. Import
dałby zależność kompilacyjną od cudzego kontrolera dla jednego stringa. Ciała żądań zostają typowanymi
rekordami: zmiana kształtu ciała ma wywalić kompilację, nie porównanie stringów.

Kopia przez granicę tekstową wymaga testu, więc `EndpointsStillExistTest` woła każdą ścieżkę i wywraca
się **tylko na 404** — „czy trasa istnieje" to inne pytanie niż „czy się zachowuje", a asercja statusu
per endpoint duplikowałaby scenariusze, które te statusy posiadają.

**Pierwszy wariant tego testu był błędny i to jest lekcja, nie anegdota.** Użył zmyślonego
`CF99999999` na założeniu, że zmapowana trasa odpowiada *o brakującym zasobie*, a nie o brakującej
trasie — i padł na `GET /cash-flow/cf=…` oraz na prognozie, bo **dla tych dwóch odpowiedzią na brak
zasobu jest właśnie 404**. Założenie było fałszywe dokładnie dla tych endpointów, dla których musiało
być prawdziwe. Teraz każda ścieżka budowana jest z istniejącego cash flow, więc 404 znaczy już tylko
jedno.

**Czego T1 świadomie nie zrobiło:** żadnego scenariusza. Przepływ ruszony dziś dochodzi do RESOLVE i
staje, więc test czekający na `IMPORTED` wisiałby cały timeout i obwinił ten moduł za pracę, której nie
ma. Scenariusze to T2–T12, a napisane jest to w javadocu bazy, żeby następna osoba nie zaczęła od
scenariusza, którego nie da się uruchomić.

### 2026-12-27 — dwa sposoby nazywania jednej grupy, i miejsce, w którym przestają się zgadzać (K11)

Rodzina zielona: **1092 testy, 18 s** — doszło 12 w `ingestion-classification`, który do dziś miał sam
pom i zero klas. K11 zrobione, **M4 i L3 odblokowane**.

Zadanie brzmiało jak formalność: sprawdzić, że `GroupKey` zgadza się z kluczem odpowiedzi silnika.
Połowa się zgadza i to było do napisania w kwadrans. Druga połowa **nie zgadza się i nie da się tego
naprawić po stronie ingestion** — a to jest właśnie ta informacja, dla której K11 blokuje L3.

**Co się zgadza.** `(pattern, bankCategory, type)` z `ContextMapping` odtwarza `MERCHANT|…` co do
znaku. Pusta kategoria banku to po obu stronach ten sam `""` — silnik pisze
`dto.bankCategory != null ? dto.bankCategory : ""`, a `GroupKey` sanityzuje nulla do `""`: **dwie
niezależne decyzje, które przypadkiem się pokrywają**, czyli dokładnie ten rodzaj, który przestaje się
pokrywać bez testu. Separator w patternie nie podrabia komponentów. Słowa klasyfikacji mapują się na
`CLASS|WORD` wyczerpująco.

**Czego się nie da.** ZMIERZONE w kodzie silnika, nie wywnioskowane z jego javadoca:
`PatternDeduplicator` grupuje po `normalizer.normalize(transaction.effectiveMerchant())`, a
`GroupKey.ofMerchant` bierze `effectiveMerchant()` **surowo**. `TransactionNameNormalizer` podnosi do
wielkich liter i wycina numery kont, daty, adresy, miasta, kody pocztowe i godziny, a potem zostawia
pierwsze kilka słów. Czyli wiersz „ZABKA NYSA 12/03/2025 REF 889211" ingestion kluczuje w całości, a
silnik raportuje pattern „ZABKA NYSA".

Istotne jest **gdzie** ten normalizator mieszka: w implementacji `bank-data-ai-categorization`, nie w
jej kontrakcie. Ingestion nie ma po swojej stronie funkcji, która zamienia jedno w drugie — i nie
powinna jej dostać, bo byłaby kopią cudzej heurystyki. Stąd wniosek dla **L3**, zapisany teraz zamiast
odkryty potem: **dopasować odpowiedź do kluczy, które już się trzyma, a nie przeliczać klucz.**
Tolerancyjnie, bo sam silnik dopasowuje się do siebie przez `equalsIgnoreCase`. I raportując sugestię
bez pasującej grupy, co L3 ma już w DoD — teraz wiadomo, dlaczego tam jest.

**Plik nie tam, gdzie zapowiadało zadanie.** Spec mówiła `ingestion-canonical/src/test/`; test stoi w
`ingestion-classification`. Tylko ten moduł ma powód widzieć **oba** słowniki, bo to on między nimi
tłumaczy. Canonical jest liściem z dwiema zależnościami i dokładanie mu kontraktu silnika, choćby w
zakresie `test`, poszerzyłoby go dla testu o cudzy typ. Moduł klasyfikacji dostał przy okazji swoje
pierwsze dwie zależności — te same, których i tak potrzebują L1 i L3, więc pom dalej mówi, czym ten
moduł jest.

**Jedna rzecz do zapamiętania o samym teście.** Pierwsza wersja parametryzowanego testu pomijała
`MERCHANT` i `UNKNOWN` wczesnym `return`-em, więc dwa z siedmiu przebiegów **nic nie asertowały**.
Zastąpione przez `@EnumSource(mode = EXCLUDE, names = {...})` plus osobny test, że ta lista znaczy
dokładnie to samo co `isAutoCategorizeable()` — bo teraz dwa miejsca mówią „wszystko poza tymi dwoma" i
mogą się rozjechać.

### 2026-12-27 — 402 wiersze to 22 grupy, i to już było zmierzone (M4)

Rodzina zielona: **1099 testów, 22 s**. Staging 43 → **50**. M4 zrobione, **Z4 odblokowane** — czyli
pierwszy import end-to-end jest teraz jednym zadaniem stąd.

**Kod grupujący już istniał**, od S6: agregacja po kluczu, trzy próbki, `valueShare` liczony z sumy
wartości bezwzględnych. Jego własny javadoc mówił wprost, że *liczba grup jest faktem dopiero po
przebiegu na prawdziwym pliku (zadanie M4)*. To jest ten przebieg.

**Liczba: 22, nie 38.** I najważniejsze: **to nie jest nowe odkrycie.** K12 zmierzyło 22 już w
październiku, licząc unikalne klucze przy generowaniu fixture'a, i zapisało to w dzienniku razem z
konsekwencją dla Pekao (165 grup, 35 pytań na 90 % wartości wobec limitu 7). M4 dostaje te same 22
**przepuszczając wyciąg przez kod produkcyjny** — `CanonicalCsvParser` → `ValidateRowsService` →
`GroupSummary`. Dwie niezależne drogi do jednej liczby są warte więcej niż każda z osobna: K12 mierzyło
*dane*, M4 mierzy *zachowanie*.

Przy okazji poprawione **wszystkie** miejsca, które wciąż mówiły „~38", bo liczba z dziennika nie
dotarła do kodu: `GroupKey`, `ValidateRows`, `RowsValidated`, `IngestionSessionEntity`,
`MaterialityFilter` oraz cztery dokumenty projektowe i dwie pozycje DoD. W `MaterialityFilter` to nie
była kosmetyka — jego javadoc twierdził, że filtr „sprowadza ~38 do najwyżej siedmiu", co brzmi jak
wygodny zapas; na wyciągu kartowym jest **165 grup i 35 pytań na 90 % wartości wobec limitu 7**, czyli
sprzeczność, którą ma rozstrzygnąć **S8**. Teraz javadoc to mówi.

**Czego DoD nie wymagało, a jest.** Odwrotna strona „duplikaty i odrzuty poza sumami grup": ten sam
wyciąg wgrany do cash flow, który już go ma, daje 402 duplikaty, zero ważnych wierszy i **zero grup** —
nic nie jest na szali, więc nie ma o co pytać. Plus trzy niezmienniki, które trzymają kształt kluczy:
suma `rowCount` po grupach równa liczbie ważnych wierszy, klucze `CLASS|` bez duplikatów i dwuczłonowe,
klucze `MERCHANT|` czteroczłonowe z kierunkiem zgodnym z `type()`.

**Dwie atrapy wyciągnięte, bo pisanie trzeciej kopii było sygnałem.** Interfejs repozytorium **trzy razy
pod rząd** miał metodę, której moja świeża atrapa nie znała (`deleteBySession`, `findAllBySession`,
`countByGroup`) — klasyczny whack-a-mole, który kończy się atrapą implementującą tylko to, co akurat
woła jeden test. Powstały `InMemoryIngestionRows` (pełne osiem metod, kluczowana po `rowId` jak
prawdziwa, bo na tym stoi idempotencja VALIDATE) i `CashFlowApiDouble` — siedem metod, których staging
**nie wolno** wołać, odmawiających głośno z nazwą metody. Te odmowy są treścią, nie wypełniaczem:
tworzenie kategorii należy do writera, rollback do conductora, a test, który w którąś z nich wejdzie,
ma się wywrócić, a nie cicho przejść na nullu.

**Jedna rzecz o `CashChangeId`:** format jest sprawdzany (`CC` plus dziesięć cyfr), więc atrapa
zbudowana na `hashCode()` wywaliła walidację i cały krok wrócił jako `FAILED` z pustym `outcome`
zamiast `RowsValidated`. Objaw był myloący — `NullPointerException` na `outcome` w teście — a przyczyna
siedziała w logu kroku. Wart zapamiętania kształt: **gdy krok odpowiada porażką, outcome jest pusty**, i
test asertujący wynik zobaczy nulla, nie komunikat.

### 2026-12-27 — pierwszy import przeszedł od pliku do cash flow, i po drodze wypadło pięć defektów (M5, Z4)

Rodzina zielona: **1118 testów, 19 s**. `vidulum-ingestion-tests`: **11**, w tym
`FirstImportEndToEndTest` — **402 wiersze z pliku do cash flow na jedno żądanie, przez brokera, bez
jednego pytania.** Szkielet działa. **M5 i Z4 zrobione.**

**Najpierw korekta tablicy: Z4 nie zależało od M5, a nie da się go zrobić bez M5.** Nieunikniona ścieżka
AUTOPILOT to `VALIDATE → RESOLVE → APPLY_RESOLUTION → PROVISION_CATEGORIES → IMPORT → MARK_IMPORTED`, a
dwa z tych kroków to dosłownie treść M5. Krawędź dopisana.

**M5: trzy polecenia magazynu**, każde idempotentne, każde w swoim pakiecie obok
`validate_rows`. `resolveWith` odmawia duplikatom i odrzutom; `markImported` pomija nieznany `rowId` bez
porażki, bo w tym momencie pieniądze są już w cash flow i porażka kazałaby sadze kompensować udany
import; `discard` kasuje wyłącznie własną sesję, bo dwa importy do jednego cash flow mogą być w locie
naraz.

**Z4: worker RESOLVE z drabinką o jednym szczeblu.** Pusty moduł `ingestion-category-resolution` dostał
pierwsze klasy: `FallbackCategoryResolver` ustala kategorię z tego, co wiersz **już niesie** — przelew
własny, potem kategoria banku, potem słowo klasyfikacji, na końcu „Uncategorized". Wszystko
oznaczone `FALLBACK` i **provisional**, z zerową pewnością: ekran przeglądu i prognoza czytają te flagi,
a fallback podany jako decyzja byłby kategorią, której nikt nie wybrał, wyglądającą na wybraną.

## Cztery defekty, wszystkie tej samej rodziny

Każdy to **informacja rozstrzygnięta w jednym kroku i zgubiona przed krokiem, który jej potrzebuje** — i
żadnego nie dało się zobaczyć bez przebiegu end-to-end. Testy komponentowe były zielone przy wszystkich
czterech.

**① Instrukcja budowana ze stanu sprzed zapisu.** `saga.next()` leci **przed** `absorb()` — słusznie, bo
najpierw trzeba rozstrzygnąć, czy odpowiedź w ogóle dotyczy bieżącego kroku. Ale saga buduje następną
instrukcję *przy okazji* decydowania, a instrukcja czyta sesję. `APPLY_RESOLUTION` powstawało z
`settledGroups()` **zanim** rozstrzygnięcia z odpowiedzi RESOLVE trafiły na grupy — i szło z pustą mapą.
Log mówił `resolved 0 of session's rows, 402 still open`, a import jechał dalej i **kończył się
sukcesem z każdym wierszem bez kategorii**. Naprawione przez odbudowanie instrukcji po zapisie
(`rebuiltFromTheWrittenSession`), nie przez zmianę kolejności w handlerze — ta kolejność jest poprawna i
nośna: najpierw zignoruj, potem zapisz, na końcu wyślij. Zły był tylko **moment komponowania ładunku**, a
`rebuildableFromTheSession` z zadania B już wcześniej nazywało kroki, których ładunek pochodzi z sesji.

**② Plan kategorii przekazywany jako `null`.** `forStep` miał w ramieniu `PROVISION_CATEGORIES` wpisane
`null` zamiast planu, a `absorb` nie zapisywał planu z `CategoriesResolved`. Resolver planował kategorie,
nikt ich nie przenosił dwa kroki dalej, writer dostawał `provisioning 0 categories` — i import wchodził
mimo to. Sesja dostała pole `categoryPlan`, bo to ona jest rekordem procesu.

**③ Test, który tego nie łapał.** Pierwsza wersja `FirstImportEndToEndTest` asertowała
`imported == valid` i przechodziła przy obu powyższych. Liczenie zaimportowanych wierszy dowodzi, że
pieniądze się przesunęły; **nie dowodzi, że przesunęły się do jakiejkolwiek kategorii**. Doszły trzy
asercje: każda grupa niesie decyzję, cash flow ma niepuste listy kategorii, liczba cash changes równa
`counters.imported()`.

**④ Grupy docierają do resolvera ogołocone — OTWARTE, dlatego Z4 jest `wip`.**
`SagaInstructions.summaryOf` buduje `GroupSummary` z `GroupRecord`, wstawiając
`null, null, null, false` w `merchant`, `bankCategory`, `classificationWord`, `selfTransfer` — bo
`GroupRecord` tych pól **nie przechowuje**. Resolver dostaje grupy pozbawione dokładnie tych trzech, na
których stoi jego drabinka, więc wszystkie 22 spadają na ostatni szczebel: plan to
`[Uncategorized/OUTFLOW, Uncategorized/INFLOW]`, dwie kategorie zamiast DoD-owych jedenastu.
Nazwy, które ten resolver **wymyśla**, były wtedy angielskie (`Uncategorized`, `Self Transfers`).
**Poprawione 2027-01-01 (c1):** `SELF_TRANSFERS` bierze teraz nazwę z kontraktu silnika, bo stara
ścieżka importu zapisuje dla tego samego ruchu `Przelewy własne`, a self-transfery to **141 z 1193**
wierszy fixture'ów — dwie pisownie znaczyły dwie kategorie dla najczęstszej decyzji obu ścieżek.
`Uncategorized` zostaje angielskie, bo nic innego tej kategorii nie nazywa, i tym samym słowem oraz
tą samą pisownią co `CanonicalRow.UNCATEGORIZED` i `MAP_TO_UNCATEGORIZED`. Te, które **pożycza** od
banku, zostają w języku wyciągu, bo przetłumaczenie ich byłoby wymyśleniem kategorii, której wyciąg
nie ma. Język nazw wymyślanych jako całość to osobne zadanie — **R11**.
Zmierzone, nie zgadnięte: fixture ma `bankCategory` w **402 z 402** wierszy i sześć różnych wartości.

Do rozstrzygnięcia przy domykaniu Z4: `GroupRecord` niesie to, czym grupa jest, albo resolver czyta te
pola z klucza (`MERCHANT|merchant|bankCategory|TYPE`). Drugie jest kuszące i ryzykowne — klucz
**sanityzuje** separator w nazwie, a parsowanie go odwraca tę ochronę.

**Z4 domknięte tego samego dnia: `GroupRecord` niesie teraz to, czym grupa jest.** Doszły `merchant`,
`bankCategory`, `classificationWord` i `selfTransfer`, a `SagaInstructions.summaryOf` **zniknęło** na
rzecz `GroupRecord.asSummary()` — mapowanie pisane poza rekordem to lista argumentów, którą ktoś musi
trzymać w kolejności, i dokładnie tak cztery z nich stały się `null`. Efekt zmierzony na pliku złotym:

```
było:  [Uncategorized/OUTFLOW, Uncategorized/INFLOW]
jest:  [Opłaty i prowizje/OUTFLOW, Przelewy wychodzące/OUTFLOW,
        Przelewy przychodzące/INFLOW, Płatności kartą/OUTFLOW]
```

**Cztery, nie jedenaście — i to jest liczba, nie porażka.** Fallback oparty na kategorii banku może dać
tylko tyle kategorii, ile bank użył, a ten wyciąg używa czterech. Jedenaście z DoD było szacunkiem z
projektu, jak 38 grup, które okazały się 22; jedenaście wymaga bogatszej drabinki (**R2**), nie innego
fallbacku. Przy okazji korekta mojego własnego pomiaru z poprzedniego wpisu: pisałem o „sześciu różnych
wartościach `bankCategory`" — to był artefakt liczenia `awk`-iem po przecinkach w pliku, który ma
przecinki wewnątrz cudzysłowów. Prawdziwe są cztery.

**Odrzucony wariant, wart zapisania:** czytanie tych pól z klucza, który je przecież wypisuje —
`MERCHANT|merchant|bankCategory|TYPE`. `GroupKey` **sanityzuje** separator w komponencie właśnie po to,
żeby nazwa kontrahenta nie podrobiła struktury klucza. Parsowanie klucza z powrotem odwraca tę ochronę:
dwaj kontrahenci różniący się tylko znakiem `|` czytaliby się jako jeden.

**Piąta rzecz, znaleziona przy domykaniu: test, który sam napisałem, był migotliwy.**
`EndpointsStillExistTest` asertował „nie-404 dla każdej ścieżki na istniejącym cash flow", a prognoza
odpowiadała 404 — **słusznie**, bo to osobna projekcja karmiona z topicu `cash_flow`, więc istnieje
okno, w którym cash flow już jest, a jego prognozy jeszcze nie. Przeszedł przy pierwszym uruchomieniu i
padł przy pełnym przebiegu modułu. Dodane `Awaitility` na projekcję — to samo, co robi UI.

**Przy okazji odnotowane:** `counters.resolved()` znaczy **grupy** po RESOLVE i **wiersze** po
APPLY_RESOLUTION — dwa znaczenia w jednym polu, pisane przez dwa ramiona `absorb()`. Asercja w teście
mówi, czym to pole jest na końcu importu, a sama dwuznaczność należy do **M12**.

### 2026-12-28 — ta sama dziura, tylko o walutę: 22,14 EUR wchodziło jako 22,14 PLN (M7)

Pełny reaktor: **39 modułów, 2689 testów, 9:42, zielone.** `ingestion-staging` 72.

**X7 dodał dwie metody dla dwóch zadań; drugiej nikt nie podłączył przez cały ten czas.**
`isSameAccount` dla M8 i `refusalFor(Money)` dla M7 — wczoraj wpiąłem pierwszą, dziś drugą. Javadoc
`RowValidator` wymieniał oba gniazda z nazwy (*„are tasks M8 and M7"*), więc to nawet nie było ukryte.
**Piąty raz tego samego wzorca w dwa dni** — i wart odnotowania jest wniosek, nie liczba: *zadanie, które
dostarcza metodę walidacyjną, a nie jej wołającego, zostawia po sobie dokładnie to.*

**Krok 0, przed duplikatem — i ta kolejność jest decyzją, nie wygodą.** Waluta jest jedynym pytaniem, na
które odpowiada sam wiersz; pozostałe trzy kroki konsultują stan cash flow. Wiersz w walucie, której ten
cash flow nie trzyma, nie może tu nigdy należeć, więc nie jest kandydatem na cokolwiek — także na
duplikat. Odpowiedź „już zaimportowany" kazałaby właścicielowi nic nie robić z wierszem, który nigdy nie
powinien był wejść. Zamrożone osobnym testem.

**Kod błędu wzięty od producenta, wbrew brzmieniu zadania.** DoD mówiło
`INGESTION_CURRENCY_MISMATCH`; użyty jest `CASHFLOW_CURRENCY_MISMATCH`, bo `refusalFor(Money)` zwraca
gotowy `CurrencyMismatchException`, który **już go niesie**. Wymyślenie własnego kodu po stronie konsumenta
to błąd spisany w CLAUDE.md — *ErrorCode, który producent już miał, nigdy do nikogo nie dociera*.

**Test DoD odsłonił pułapkę w konstrukcji fixture'a.** Pierwszy przebieg odrzucił **14 wierszy zamiast 2**,
a komunikat porażki wypisał id i walutę każdego — od razu było widać, że 12 jest w PLN. To styczeń 2026: w
SETUP okno przyjmuje tylko miesiące **historyczne**, a `activePeriod` stał dokładnie na ostatnim miesiącu
wyciągu. Zachowanie poprawne, ale liczba w teście znaczyłaby dwie rzeczy naraz. **Komunikat porażki
wypisujący dane, a nie samą liczbę, zarobił na siebie w pierwszym uruchomieniu.**

**Konstruktor `RowValidator` zwinięty przy okazji, bo alternatywą było doklejanie.** `ImportWindow` +
`thisCashFlowsAccount` + `cashFlowIsOpen` → jeden `CashFlowSkeletonView`; sześć parametrów na cztery. M7
potrzebował **czwartego** plasterka tego samego obiektu — trzy slajsy jednego widoku to już nie parametry,
tylko zaproszenie do rozjechania się.

### 2026-12-28 — wyciąg z cudzego konta wchodził po cichu, a prowizje udawały przelewy własne (M8)

`vidulum-ingestion-staging` **66 testów**, `vidulum-ingestion-tests` **22** — zielone. M8 zamknięte.

**To była blokada bez klucza — czwarty raz tego samego wzorca w ciągu jednego dnia.**
`CashFlowSkeletonView.isSameAccount` powstało w X7 **wprost po to**, żeby M8 dało się zrobić, i przez cały
ten czas jego jedynymi wołającymi były własny test i `OwnedAccounts` (odpowiadające na inne pytanie).
Razem z `CashFlowStatus.CLOSED`, którego nic nie ustawia, i atestacją miesiąca bez endpointu — trzy
mechanizmy obronne napisane i niepodłączone. **Zielony test na metodzie walidacyjnej dowodzi, że metoda
działa, nie że ktoś jej używa.** Reguła na przyszłość: nowa metoda walidacyjna w kontrakcie bez wołającego
w produkcji to nie jest skończone zadanie.

**Reguła rozstrzygania: większością, nie jednomyślnością.** Nest nazywa jeden rachunek we wszystkich 402
wierszach, ale **Pekao nazywa swój główny w 784 z 791**, a siedem pozostałych wskazuje dwa inne rachunki,
jeden zapisany gołym NRB. „Każdy wiersz musi się zgadzać" odrzuciłoby prawdziwy wyciąg; „weź pierwszy
wiersz" oddałoby werdykt temu, od którego końca bank wyeksportował. **Milczenie nie jest niezgodnością** —
plik bez kolumn rachunku nie mówi nic o tym, czyj jest, i odrzucenie go byłoby wymyśleniem dowodu.

**Znalezisko, które wyszło dopiero z wymuszenia zgodności: prowizje bankowe były przelewami własnymi.**
`counterpartyAccount()` cofa się do przeciwnej kolumny, gdy semantyczna jest pusta — celowo, bo AI czasem
zapisuje rachunek nie tam. Ale **31 wierszy Nesta nie ma kontrahenta w ogóle, 30 z nich to prowizje**, więc
cofnięcie oddaje dla nich **własny rachunek właściciela**. Gdy ten rachunek jest w profilu — a po M8 musi
zgadzać się z cash flow — każda prowizja stawała się transferem między własnymi kontami i **wypadała z
wydatków**. Prognoza po cichu zaniżałaby koszty banku.

Defekt był **utajony, nie nieobecny**: test używał IBAN-u nieobecnego w pliku, więc cofnięcie nigdy nie
trafiało. **Wymuszenie jednej reguły uruchomiło drugi, dotąd nieosiągalny błąd** — i to jest argument za
tym, żeby takie zmiany robić z pełnym przebiegiem testów, nie modułowym. Rozróżnienie jest subtelne, bo
oba przypadki czytają **tę samą kolumnę**: przy podmianie kolumn stoi tam *inny* rachunek właściciela, przy
prowizji *ten* cash flow. Naprawa: `RowValidator` dostaje rachunek swojego cash flow i wyklucza go.
Dowodem był `GoldenFileGroupingTest` — liczba grup spadła z 22 na 21, zanim to naprawiłem.

**Znalezisko: `FIXTURE_IBAN` miał kłamliwy javadoc.** „IBAN, do którego należą kanoniczne fixture'y" — a
była to liczba **niewystępująca w żadnym z nich**, której jedyną zaletą była poprawność formatu. Dopóki nic
nie porównywało rachunków, nieprawda nie miała jak wyjść. Zastąpione `NEST_IBAN` i `PEKAO_IBAN`, z liczbami
wierszy w javadocu.

**Luka w pokryciu, znaleziona dopiero na pytanie o pokrycie.** Po napisaniu walidacji miałem testy
jednostkowe reguły, regresję prowizji i test end-to-end — i wyglądało to komplet. Nie było jednak dowodu na
**najważniejsze zdanie z DoD: „odrzucona przed zapisem wierszy"**. Test integracyjny nie umie go postawić,
bo do magazynu wierszy nie zajrzy (S11), a licznik, którego użyłem, byłby zerowy tak czy inaczej.
`ValidateRowsComponentTest` mógł zapytać repozytorium wprost — ale **nie miał ani jednego przypadku
odmowy**, bo jego wiersze mają `null` w kolumnach rachunku i wszystkie 11 testów przechodziło gałęzią
„milczenie nie jest niezgodnością". **Komplet zielonych testów komponentowych nie znaczy, że nowa gałąź jest
dotknięta.** Dołożone dwa przypadki i sabotaż; 66 → 68 testów modułu.

**Reguła bez własnej klasy — dwie korekty pod rząd, obie na przeglądzie.** Walidacja wylądowała
najpierw w rekordzie `StatementAccount(BankAccountId, int namedByRows, int rowsTotal)` w `policy/`.
Pierwsze pytanie obnażyło liczniki: **jeden czytelnik w produkcji**, napis w komunikacie, przy regule bez
progu — czyli dokładnie ten kształt pola, który cicho się dezaktualizuje. Drugie obnażyło resztę: rekord o
jednym polu, które samo jest typem wartości, to opakowanie bez zawartości. Reguła jest dziś prywatną
metodą w jedynym module, który ją woła.

**Argument, którym broniłem wydzielenia, nie wytrzymał pomiaru** — i to jest lekcja z tego fragmentu.
Twierdziłem, że osobna klasa kupuje tanie testy jednostkowe zamiast drogich komponentowych. Sprawdzone:
`@BeforeEach` testu komponentowego **już istniał**, więc pięć nowych przypadków kosztowało zero setupu.
**Koszt testowania przez serwis trzeba zmierzyć, a nie oszacować** — bo szacunek wyszedł na korzyść
rozwiązania, które akurat napisałem.

**Zakres świadomie niepełny: v1 nadal wpuszcza cudzy wyciąg.** `bank-data-ingestion` tej walidacji nie
dostał, bo zadanie obejmuje `ingestion-staging`, a v1 ginie w X4 — ale **v1 jest dziś ścieżką produkcyjną**,
więc dziura opisana w M8 jest tam otwarta do czasu X4.

### 2026-12-28 — prognoza jako dowód, i trzy scenariusze, których nie da się wysterować (T3, T5)

`vidulum-ingestion-tests`: **21 testów, 1:30, zielone.** T3 i T5 zrobione; T4 i T6 **nietknięte** — blokuje
je odpowiednio 8 i 6 otwartych zadań, i nie są to testy, tylko moduły funkcjonalne (L1, R1 są wspólnym
początkiem obu ścieżek).

**T3: brakowało jedynej asercji, która cokolwiek dowodzi o skutku.** Reszta stała od Z4 — faza, liczniki,
22 grupy, kategorie, jedno żądanie. Nie było **prognozy**, a import może przejść bezbłędnie i położyć
wyciąg miesiąc obok; dokładnie dlatego kontrakt niesie `ZonedDateTime`, a nie `LocalDate`. Oczekiwanie
liczone z pliku, nie wypisane: tabela 36 miesięcy byłaby drugą kopią wyciągu, a kopia jest tym, co się
dezaktualizuje — czego „11 kategorii" z tego samego zadania jest dowodem.

**Dwie liczby T3 były nieprawdziwe:** 381 cash changes → **402**, 11 kategorii → **4** (36 miesięcy się
zgadzało). Ta sama 381 stała w T7 i w DoD M3 — poprawione. Tablica ostrzegała w sekcji „Poprawione od
razu", że liczby z tamtego przykładu są ilustracyjne, a mimo to w prozie trzech zadań stały jak fakty.
**Ostrzeżenie w jednym miejscu nie unieważnia liczby powtórzonej w trzech innych.**

**Mój błąd, ten sam dwa razy w jednej sesji.** Pierwsza wersja pomocnika T3 dzieliła wiersze po
przecinkach, z komentarzem twierdzącym, że plik nie cytuje pól zawierających przecinek. **Cytuje — 25 z
402 wierszy**, np. `"Silva Silva, Warszawa"` — więc kwota wychodziła z sąsiedniej komórki. Identyczna
pomyłka z `awk` kazała mi wcześniej zobaczyć sześć kategorii banku zamiast czterech. Naprawa to nie
lepszy parser, tylko **produkcyjny** `CanonicalCsvParser`: druga implementacja CSV w teście to druga
ścieżka mapowania.

**T5: powodu odrzutu nie dało się zapytać, więc został dowiedziony różnicowo.** Per-wierszowe `ErrorCode`
nie są na widoku sesji — wychodzą przez `GET /rows`, czyli **S11**. Sama liczba „6 odrzuconych"
przeszłaby tak samo, gdyby odrzucono je za zły numer rachunku. Ten sam plik na cash flow ze `startPeriod`
2021-01 wpuszcza cztery wczesne wiersze i nadal odrzuca dwa z przyszłości; zmieniło się wyłącznie okno
importu. **Gdy nie da się zapytać o powód, różnica między dwoma przebiegami jest powodem.** To samo
ograniczenie zostawia `duplicateOfCashChangeId` niesprawdzone — dług przypisany do S11.

**Trzy rzeczy, których nie da się dziś wysterować, i każda jest osobnym znaleziskiem:**
- **`CashFlowStatus.CLOSED` nie jest ustawiany nigdzie w kodzie produkcyjnym.** Strażnik istnieje
  (`skeleton.isClosed()` → `CASHFLOW_CLOSED`), ścieżki do stanu nie ma
- **atestacja miesiąca nie ma endpointu** — komenda i handler są, nadawcę mają tylko trzy generatory
  testowe. To jest X8, i oba te przypadki mają ten sam kształt: blokada jest, klucza nikt nie przekręca
- **wiersze sesji nie są czytelne przez HTTP** — S11

**Sprzeczność w specyfikacji 09 §B.** „Ten sam plik dwa razy → `duplicate == 402`" i „te same bajty → ta
sama sesja" nie mogą być prawdziwe naraz: `findBySha256` nie filtruje po fazie, więc identyczne bajty
zawsze oddają pierwszą sesję. Test duplikatów używa pliku o **tych samych transakcjach i innych
bajtach** — wyciąg wyeksportowany ponownie, wiersze odwrócone. Banki eksportują od najnowszych albo od
najstarszych, zależnie od tego, gdzie się kliknie.

**Sabotaż na asercji z własnym `equals`.** `MonthTotals` porównuje przez `compareTo`, bo `1234.50` i
`1234.5` to te same pieniądze, a `BigDecimal.equals` się z tym nie zgadza — błąd w takim `equals`
czyniłby wszystko równym i test byłby zielony na zawsze. Doliczenie **jednego grosza** do jednego
miesiąca wywala go, po pełnym oknie 137 s, bo warunek nigdy nie trafia.

### 2026-12-28 — `exists` odpowiadało na swoje pytanie tym samym odczytem (X10 domknięte)

**X10 zrobione w całości.** Ostatni punkt — usunięcie `exists` — też nie potrzebował X4, co jest
**drugim przypadkiem tego samego błędu na tej tablicy w ciągu jednego dnia**. Warto to zapisać jako
regułę, a nie jako dwa zdarzenia.

**Reguła: zależność od X4 trzeba było zmierzyć, nie odziedziczyć.** Tablica dwukrotnie twierdziła, że
coś czeka na usunięcie v1, bo „główny konsument znika". Za każdym razem pomiar po polu kontraktu
pokazywał co innego: podział po klastrach nie dotykał niczego, co X4 rozstrzyga, a `exists` miało
dwóch konsumentów zamiast deklarowanego jednego poza v1 — wpis „po X4 zostaje `bank-data-adapter`"
pochodził z mojego grepa po nazwie metody, który złapał `cacheService.exists`. **Mierzyć po typie
pola, nie po nazwie metody**, i mierzyć zanim wpisze się zależność do grafu.

**Uzasadnienie `exists` było nieprawdziwe — i to dało się zmierzyć w pięciu linijkach.** Javadoc mówił,
że kazanie wołającym pobrać skeleton „byłoby proszeniem o dane po to, by je wyrzucić". In-process obie
metody robiły ten sam `findById`; po HTTP obie wołały **ten sam** `fetch(cashFlowId)`, czyli ten sam GET
i ten sam payload. Metoda nie oszczędzała pobrania, przed którym miała chronić — wyrzucała ten sam
wynik o warstwę głębiej. **Uzasadnienie wydajnościowe w javadocu jest twierdzeniem, nie dokumentacją;
da się je sprawdzić i czasem jest fałszywe.**

**Semantyka jednak NIE była tożsama, i to był właściwy przedmiot analizy.** `exists` odpowiada
„dokument jest", a `skeletonOf` — „dokument jest **i daje się opisać**": trzy dereferencje rachunku,
waluta i `requireNonNull` na pięciu polach widoku mogą rzucić tam, gdzie `exists` odpowiadało `true`.
Rozbieżność wykluczona pomiarem, nie założeniem: rachunek jest obowiązkowy w obu komendach tworzących
i waliduje IBAN, `status` jest zawsze ustawiany, a **v1 już dziś woła `skeletonOf` na tych samych cash
flow w siedmiu handlerach** — w tym w `StageTransactionsCommandHandler`, bez którego sesja stagingu nie
może istnieć. Zostaje jeden teoretyczny przypadek: mapowania dla zniekształconego cash flow dałyby teraz
500 zamiast zapisu. Nie jest oczywiste, że zapis był lepszy.

**Najpierw test, potem podmiana — bo strażnik nie miał pokrycia.** `BankDataIngestionErrorHandlingTest`
sprawdzał brak sesji, zadania i mapowania, ale **nie brak cash flow**, więc ani stan przed, ani po nie
był niczym przypięty. Dwa nowe przypadki 404 przeszły z `exists` i przeszły po podmianie. Drugi pinuje
też **kolejność sprawdzeń** na accept-ai — cash flow przed sesją stagingu — bo to jest zachowanie, które
widzi konsument, a sama podmiana mogłaby je przestawić bez jednego czerwonego testu.

**Potknięcie narzędziowe:** do usunięcia deklaracji użyłem licznika klamer, a **deklaracja w interfejsie
kończy się średnikiem**. Skrypt znalazł pierwszą `{` dalej w pliku — wewnątrz `{@link ...}` w javadocu
następnej metody — i zjadł jego początek. Wyłapane diffem (`−20 +1` przy spodziewanych ~14 liniach).
Implementacje usuwane już dopasowaniem całych bloków.

**Kaskada, którą to uruchomiło.** Oba handlery v1 zeszły z kompozytu na wąskie interfejsy, więc
`CashFlowModuleApi` został z **jedną własną metodą**: `rollbackImport`, o jednym wołającym, też w v1.
**X4 jest teraz ostatnim powodem istnienia tego kompozytu.**

### 2026-12-28 — kontrakt podzielony, 47 odmów skasowanych, i reguła, która przeszła jako pusta (T13, X10 ⑥)

Pełny reaktor zielony: **39 modułów, 2226 testów, 9:17** — przyrost o dokładnie 3, tyle ile nowych
reguł ArchUnit. **T13 zrobione, X10 zostaje `open`** tylko na to, co naprawdę czeka na X4.

**Bramka, która nie istniała.** Tablica twierdziła, że T13 czeka na X10, a X10 na X4 — domknięcie
przechodnie dawało **19 otwartych zadań**, czyli praktycznie całą resztę migracji. Uzasadnienie brzmiało:
podział objąłby `exists` i `rollbackImport`, „których główny konsument znika w X4". Zmierzone po polu
kontraktu, nie po nazwie metody: `exists` ma **dwóch** konsumentów, obu w v1, a `rollbackImport` ma już
właściciela w v2 (writer, specyfikacja 08). X4 nie rozstrzyga żadnej z nich. Obie zostały na
**kompozycie**, cztery wąskie interfejsy powstały od razu, a T13 wykonało się bez X10.

**Pierwszy pomiar był mój własny błąd.** Szukałem `.exists(` w całym repo i złapałem
`cacheService.exists` w `bank-data-adapter`, z czego ogłosiłem, że `exists` przeżywa X4. Nie przeżywa —
tablica miała rację. **Mierzyć po typie pola, nie po nazwie metody.**

**Klastry wyszły inne, niż zakładała tablica.** Zakładano trzy, z `alreadyImported` w klastrze importu.
Staging potrzebuje `skeletonOf` **i** `alreadyImported`, a writer żadnego z nich — gdyby `alreadyImported`
siedziało z zapisem, staging odmawiałby trzech metod zamiast zera. Osobny interfejs ma też powód
kosztowy: skeleton jest O(1) niezależnie od historii, `alreadyImported` rośnie z nią, i to jest dokładnie
powód, dla którego kontrakt odmawia bycia polem skeletonu.

**Reguła napisana w złym module przeszła jako pusta.** Trzy reguły granicy trafiły najpierw do
`ModuleBoundariesArchTest` w `vidulum-app` — i **nie dopasowały ani jednej klasy**, bo bootstrap nie
zależy od żadnego modułu rodziny conductora. Wyłapał to `failOnEmptyShould` ArchUnita, nie przegląd kodu.
Przeniesione do `vidulum-ingestion-tests`. Natomiast reguły o `recurring-rules` musiały pójść **z
powrotem** do `vidulum-app`, bo ten moduł testowy z kolei nie widzi recurring-rules. Wniosek na przyszłość:
**zanim napiszesz regułę ArchUnit, sprawdź, czy jej cel jest na classpathzie tego modułu** — i potwierdź
sabotażem, bo zielony test w złym miejscu niczego nie dowodzi.

**Sabotaż dwa razy, i raz był nierozstrzygający.** `install -DskipTests` **kompiluje** testy, więc build
padł, zanim zepsuty jar powstał — reguła przeszła na starym artefakcie i wyglądało to na dowód.
Dopiero `-Dmaven.test.skip=true` przepchnął sabotaż do jara i reguła zgłosiła dwa naruszenia.

**Zielone testy po zawężeniu też bywają sygnałem ostrzegawczym.** W `recurring-rules` podmiana pól na
wąskie typy skompilowała się i przeszła od razu — bo trzy testy robiły `mock(CashFlowModuleApi.class)`,
a mock kompozytu przechodzi przez wąski parametr. Zawężenie nie ćwiczyło niczego, dopóki mocki nie
zostały zawężone razem z polami.

**Dwa defekty w kontrakcie, które ujawnił dopiero rozdział plików.** Javadoc `rollbackImport` **wisiał
osierocony** nad `appendExpected` — dwa bloki pod rząd, a sama metoda bez dokumentacji. A javadoc
`importHistorical` twierdził „Not idempotent, and that is a real gap… a bank's transaction id has nowhere
to go in `CashChangeSnapshot`" — nieaktualne od dnia wcześniej, bo `CashFlow.findImported` zwraca id z
pierwszego importu i nic nie zapisuje. **Kontrakt mówił konsumentom coś odwrotnego niż prawda.**

**Bilans odmów: 47 → 2.** Zostały dwie w writerze, odporne na podział interfejsu: `ProvisionCategoriesService`
i `ImportRowsService` to dwie usługi jednego modułu o jednej roli, a test komponentowy ćwiczy jedną naraz.
Obie noszą javadoc mówiący to wprost. Liczba wróci do ~10 po X9 i X2, gdy `CashFlowImportModuleApi` urośnie
do pięciu metod — **nie dzielić tego z wyprzedzeniem**, rozcięcie będzie tanie, gdy konsumenci już
wstrzykują wąskie typy.

### 2026-12-27 — jedna nazwa i para zamiast rekordu (X10 w połowie)

Pełny reaktor zielony: **39 modułów, 2223 testy, 9:44**. Z sześciu punktów X10 zrobione **dwa — te,
które nie potrzebowały X4**. Zadanie zostaje `open`.

**① Jedna nazwa — i typ.** `sourceId` żył w dwóch typach i nigdzie indziej w repo, a ten **sam**
kontrakt po stronie zapisu mówi `bankTransactionId` (`HistoricalCashChange`) — zapisywało się jedną
nazwą, odczytywało drugą. Ujednolicone na `bankTransactionId`, bo to słowo jest już kontraktem
tekstowym w kolumnie kanonicznego CSV i w payloadzie na topicu.

Przy okazji **przestało być `String`-iem**: powstał `common.BankTransactionId`, bo ta wartość jechała
gołym stringiem przez jedenaście klas, dwa transporty i kolumnę CSV, **obok `CashChangeId`, z którym
jest rutynowo parowana** — i nic poza nazwą parametru nie broniło przed zamianą ich miejscami.
`find(bankTransactionId)` zwracające `CashChangeId` jest całym kontraktem `ImportedTransactions`; przy
obu stronach typowanych pomylenie kolejności przestaje się kompilować.

Granica przebiega tak, jak w `Compensations`: **domena i kontrakty trzymają typ, magazyn i DTO
zostają tekstem**. Jeden wyjątek wymuszony kształtem — `IngestionRowEntity.original` to cały
`CanonicalRow`, więc pole jest poddokumentem i ścieżka indeksu musiała pójść na
`original.bankTransactionId.value`.

**Trzy potknięcia warte zapisania.** `mvn install -q` nie skompilował nowej klasy, bo build był
inkrementalny — objawiło się jako „cannot find symbol" na imporcie przy pozornie udanym install. Masowa
podmiana regexem w testach zepsuła konkatenacje (`of("TXN") + index`) i zjadła nawias zamykający w pięciu
miejscach. A testy integracyjne rzuciły `NoSuchMethodError`, bo `vidulum-cashflow` był **skompilowany, ale
nie zainstalowany** — moduł zależny brał stary jar z lokalnego repozytorium, dokładnie jak ostrzega
CLAUDE.md.

**③ Para zamiast rekordu.** `ImportedTransaction` skasowany; mapa to teraz
`Map<String, CashChangeId> byBankTransactionId`. Zniknęły: trzy nieczytane pola, **zdublowany klucz**
(`sourceId` był kluczem mapy **i** polem wartości, przy czym nic nie pilnowało, by się zgadzały), dwa
`importedFrom` w produkcji i wymyślanie czterech wartości w każdej atrapie. `all()` też — woływały go
wyłącznie testy.

**Czego to kosztowało i co z tym zrobiłem.** Pola `paidDate`, `money` i `categoryName` miały
**udokumentowaną intencję** — ekran listy duplikatów, na którym człowiek może zweryfikować twierdzenie
„12 z 402 wierszy to duplikaty". Sprawdziłem: konsument nie istnieje, a jedyne zadanie, które planuje
raport duplikatów (**W5**), prosi o „id kolidującego cash change", nie o szczegóły. Więc pola poszły
zgodnie z regułą domu: kontrakt pisze się, gdy istnieje konsument.

**Ale jedna asercja nie była ozdobą.** `money().getAmount()` w teście HTTP było **jedynym miejscem w
całym repozytorium**, które sprawdzało, że skala `Money` przeżywa round-trip przez JSON — czyli
dokładnie ten defekt, który CLAUDE.md opisuje (`1234.50` wracające jako `1234.5`, równe pod
`compareTo`, nierówne pod `equals`). Zwężenie kontraktu skasowałoby ją po cichu.

Zamiast tego **przeniesiona**: nowy test w tej samej klasie czyta `GET /cash-flow/cf={id}` i asertuje
`99.90` na `cashChanges[].money`. Pieniądze nadal tamtędy przechodzą — to jest endpoint, z którego
czyta przeglądarka i z którego korzysta sam transport HTTP — więc własność została tam, gdzie ma sens,
zamiast zniknąć razem z polem.

**Czego nie zrobiono i dlaczego:** `exists` ma jeszcze konsumenta w v1 (`bank-data-ingestion`), a
podział po klastrach objąłby `exists` i `rollbackImport`, których główny konsument znika w **X4**.
Przepisanie `BootstrapWiresEveryModuleTest` na asercję per interfejs wynika z podziału, więc czeka
razem z nim. `CashFlowApiDouble` nadal stoi — jego siedem odmów znika dopiero przy podziale, co jest
treścią **T13**.

## Graf zależności

```mermaid
flowchart LR
    classDef p0 fill:#FFCDD2,stroke:#C62828,color:#B71C1C
    classDef p1 fill:#FFE0B2,stroke:#E65100,color:#BF360C
    classDef p2 fill:#E3F2FD,stroke:#1565C0,color:#0D47A1
    classDef p3 fill:#ECEFF1,stroke:#546E7A,color:#263238
    classDef done fill:#C8E6C9,stroke:#2E7D32,color:#1B5E20

    K1["K1 Analiza stanu obecnego i projekt sagi…"]:::done
    K2["K2 Specyfikacje per moduł: kontrakty, me…"]:::done
    K3["K3 Audyt granic artefaktów i potwierdzen…"]:::done
    K4["K4 Agregator vidulum-app-ingestion i mie…"]:::done
    K5["K5 ingestion-canonical: słownik wiersza…"]:::done
    K6["K6 ingestion-intake: parser CSV bez Spri…"]:::done
    K7["K7 Protokół: SagaInstruction, StepReply,…"]:::done
    K8["K8 Dwanaście poleceń sagi i dwanaście gn…"]:::done
    K9["K9 Osiem ErrorCode w shared-kernel jedny…"]:::done
    K10["K10 Testy kontraktowe protokołu"]:::done
    K11["K11 GroupKey zgodny z ContextMapping siln…"]:::done
    K12["K12 Fixture kanoniczny dla dwóch banków"]:::done
    K13["K13 Katalog kluczy konfiguracyjnych z war…"]:::done
    K14["K14 Dopełnienie pól typów wyników kroków"]:::done
    K15["K15 Money.plus i minus nie pilnują waluty"]:::done
    L1["L1 Worker klasyfikacji i mapowanie na ko…"]:::p1
    L2["L2 Cache odpowiedzi modelu z czyszczeniem"]:::p1
    L3["L3 Odwzorowanie odpowiedzi silnika na gr…"]:::p1
    L4["L4 Porażka klasyfikacji nie zabiera impo…"]:::p1
    M1["M1 Kontrakt magazynu wierszy, tylko do c…"]:::done
    M2["M2 Encja wiersza, indeksy, TTL, cleaner"]:::done
    M3["M3 Walidacja wiersza w jednej, zamrożone…"]:::done
    M4["M4 Grupowanie wierszy i udział w wartości"]:::done
    M5["M5 Zastosowanie rozstrzygnięcia, oznacze…"]:::done
    M6["M6 Chunkowanie polecenia walidacji"]:::p1
    M7["M7 Waluta wiersza wobec waluty cash flow"]:::done
    M8["M8 Wyciąg musi należeć do tego cash flow"]:::done
    M9["M9 Która data rządzi miesiącem transakcji"]:::p2
    M12["M12 Autoryzacja, storno i rozliczenie to…"]:::p1
    M14["M14 Pusty kontrahent: opłata banku nie ma…"]:::p1
    R1["R1 Moduł rozstrzygania i trwałe mapowania"]:::done
    R2["R2 CategoryLadder: sześć priorytetów w j…"]:::done
    R3["R3 Przebieg pierwszy: darmowa drabina be…"]:::p1
    R4["R4 Przebieg drugi z sugestiami i progami"]:::p1
    R5["R5 Plan kategorii: rodzice przed dziećmi"]:::p1
    R6["R6 Nauka z decyzji człowieka"]:::p1
    R7["R7 Zapominanie: pierwszy konsument forget"]:::p2
    R8["R8 Drugi upload tego samego banku nie py…"]:::p1
    R9["R9 Generyczne kategorie banku nie są dop…"]:::p1
    R10["R10 Próg tworzenia nowej kategorii dla og…"]:::p2
    R11["R11 Jeden język nazw kategorii, razem z p…"]:::p2
    S1["S1 Encja sesji: jedna maszyna stanów z F…"]:::done
    S2["S2 IngestionSaga jako czysta funkcja"]:::done
    S3["S3 StepDispatcher in-process i przełączn…"]:::done
    S4["S4 Start sesji: pre-flight, parsowanie,…"]:::done
    S5["S5 REST v2: start, widok sesji, lista"]:::done
    S6["S6 Odbiór odpowiedzi kroków i idempotenc…"]:::done
    S7["S7 Jedna aktywna sesja na cash flow w fa…"]:::done
    S8["S8 AutonomyPolicy i filtr istotności"]:::p1
    S9["S9 Decyzje usera w jednym żądaniu"]:::p1
    S10["S10 TTL decyzji: polityka zamiast utraty…"]:::p1
    S11["S11 Podgląd wierszy sesji przez staging-a…"]:::p1
    S12["S12 Kafka: topici poleceń, topic odpowied…"]:::done
    S13["S13 Tabela przejść sagi jako dokument, ni…"]:::p0
    S15["S15 Endpoint przerwania sesji"]:::p1
    S16["S16 Jaki procent wartości pokryły zadane…"]:::p1
    S17["S17 Tryb sesji: backfill czy dowgranie"]:::p1
    S18["S18 Wyrównanie salda na koniec każdego wg…"]:::p1
    S19["S19 Osiemnasta kolumna: saldo po operacji"]:::p1
    S20["S20 Pokrycie danych: luki, nachodzenie, z…"]:::p1
    T1["T1 Moduł testów integracyjnych i jego ba…"]:::done
    T2["T2 Reguły architektoniczne rodziny, zero…"]:::done
    T3["T3 Przepływ udany: AUTOPILOT na 402 wier…"]:::done
    T4["T4 Przepływ z decyzjami: ≤7 pytań, jedno…"]:::p1
    T5["T5 Walidacja i odmowy na działającym ser…"]:::done
    T6["T6 Porażki i kompensacja end-to-end"]:::p2
    T7["T7 Odzysk po zgubionej odpowiedzi"]:::p2
    T8["T8 Storage: indeksy, wersje, cleanery"]:::p1
    T9["T9 Kafka jako kontrakt i parytet transpo…"]:::p1
    T10["T10 Test słownika klasyfikacji wobec adap…"]:::p1
    T11["T11 Bootstrap: wiring, zależności, cleane…"]:::done
    T12["T12 Zegar testowy rodziny: stały i przesu…"]:::p1
    T13["T13 Atrapy kontraktu cash flow: najpierw…"]:::done
    U1["U1 Ekran startu i trzy odmowy wejściowe"]:::p1
    U2["U2 Warstwa pollingu i jedno źródło stanu"]:::p1
    U3["U3 Ekran przetwarzania z krokami i odrzu…"]:::p1
    U4["U4 Ekran decyzji: jeden ekran, jedno żąd…"]:::p1
    U5["U5 Ekran importu, sukcesu i atestacji"]:::p1
    U6["U6 Ekrany porażki, importu częściowego i…"]:::p2
    U7["U7 Sesja zamknięta: TTL, przerwanie, wyg…"]:::p2
    U8["U8 Ekrany trybu ciągłego"]:::p2
    U9["U9 Ekran potwierdzenia salda i wyrównania"]:::p1
    U10["U10 Oś pokrycia danych"]:::p2
    W1["W1 Ponowienia, backoff i rozróżnienie FA…"]:::p2
    W2["W2 Łańcuch kompensacji per faza"]:::p2
    W3["W3 Odzysk po awarii: krok bez odpowiedzi"]:::p2
    W4["W4 DLQ dla poleceń i odpowiedzi"]:::p2
    W5["W5 Częściowy import i raport odrzutów"]:::p2
    W6["W6 Retencja: dane znikają, rekord proces…"]:::p2
    X1["X1 recategorize: dziś NIE MA jak poprawi…"]:::p1
    X2["X2 deleteImported w cashflow-api → kompe…"]:::p1
    X3["X3 Topic faktów i pierwszy konsument w r…"]:::p3
    X4["X4 Parytet z v1 i wyłączenie bank-data-i…"]:::p3
    X5["X5 Dokumentacja: CLAUDE.md i przewodnik…"]:::p3
    X6["X6 Lista kontrolna parytetu v1 do v2"]:::p3
    X7["X7 Rachunek bankowy w kontrakcie cashflow"]:::done
    X8["X8 Endpoint atestacji miesiąca — opcjona…"]:::p3
    X9["X9 confirmBalance w cashflow-api"]:::p1
    X10["X10 Porządek w CashFlowModuleApi: jedna n…"]:::done
    Z1["Z1 Tworzenie kategorii jako osobny, niep…"]:::done
    Z2["Z2 Import wierszy do cash flow z postępem"]:::done
    Z3["Z3 Wycofanie importu z prawdziwymi liczb…"]:::p1
    Z4["Z4 Pierwszy import end-to-end bez pytań…"]:::done

    K1 --> K2
    K2 --> K3
    K3 --> K4
    K4 --> K5
    K5 --> K6
    K4 --> K7
    K5 --> K8
    K7 --> K8
    K3 --> K9
    K8 --> K10
    K5 --> K11
    K8 --> K11
    K3 --> K12
    K7 --> K13
    K7 --> K14
    K9 --> K15
    K8 --> L1
    M1 --> L1
    L1 --> L2
    K11 --> L3
    L1 --> L3
    L1 --> L4
    S2 --> L4
    K7 --> M1
    M1 --> M2
    K8 --> M3
    M2 --> M3
    K11 --> M4
    M3 --> M4
    K8 --> M5
    M2 --> M5
    M3 --> M6
    K9 --> M7
    M3 --> M7
    X7 --> M7
    M3 --> M8
    X7 --> M8
    M3 --> M9
    M4 --> M12
    M3 --> M14
    K7 --> R1
    K8 --> R2
    R1 --> R2
    R2 --> R3
    L3 --> R4
    R3 --> R4
    R2 --> R5
    R1 --> R6
    S9 --> R6
    R1 --> R7
    R4 --> R8
    R6 --> R8
    R2 --> R9
    R5 --> R10
    K7 --> S1
    K8 --> S2
    S1 --> S2
    S2 --> S3
    K6 --> S4
    S1 --> S4
    S4 --> S5
    S2 --> S6
    S3 --> S6
    S4 --> S7
    S2 --> S8
    S5 --> S9
    S8 --> S9
    S9 --> S10
    M2 --> S11
    S5 --> S11
    K8 --> S12
    S3 --> S12
    S6 --> S12
    S2 --> S13
    S5 --> S15
    S8 --> S16
    S4 --> S17
    S17 --> S18
    S19 --> S18
    S20 --> S18
    X9 --> S18
    K5 --> S19
    S17 --> S20
    K12 --> T1
    M3 --> T1
    S12 --> T1
    Z2 --> T1
    T1 --> T2
    T1 --> T3
    Z4 --> T3
    R4 --> T4
    S9 --> T4
    T1 --> T4
    M3 --> T5
    T1 --> T5
    L4 --> T6
    T1 --> T6
    W2 --> T6
    T1 --> T7
    W3 --> T7
    L2 --> T8
    M2 --> T8
    R1 --> T8
    S1 --> T8
    T1 --> T8
    M6 --> T9
    S12 --> T9
    T1 --> T9
    K5 --> T10
    T1 --> T10
    S5 --> T11
    T1 --> T11
    T1 --> T12
    S5 --> U1
    S7 --> U1
    S5 --> U2
    M3 --> U3
    U2 --> U3
    S9 --> U4
    S16 --> U4
    U2 --> U4
    U2 --> U5
    Z2 --> U5
    U2 --> U6
    W2 --> U6
    W5 --> U6
    S10 --> U7
    S15 --> U7
    U2 --> U7
    S17 --> U8
    U5 --> U8
    S18 --> U9
    U5 --> U9
    S20 --> U10
    U5 --> U10
    S6 --> W1
    M5 --> W2
    R7 --> W2
    S2 --> W2
    Z3 --> W2
    W1 --> W3
    S12 --> W4
    S5 --> W5
    Z2 --> W5
    M2 --> W6
    S1 --> W6
    T3 --> X1
    W2 --> X2
    W4 --> X3
    T3 --> X4
    T4 --> X4
    T5 --> X4
    T6 --> X4
    X4 --> X5
    T5 --> X6
    K3 --> X7
    S17 --> X8
    X7 --> X9
    K8 --> Z1
    M1 --> Z1
    M2 --> Z2
    Z1 --> Z2
    Z1 --> Z3
    M4 --> Z4
    M5 --> Z4
    S12 --> Z4
    Z2 --> Z4
```
