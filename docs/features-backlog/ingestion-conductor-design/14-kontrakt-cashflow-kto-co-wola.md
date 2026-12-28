# 14 · Kontrakt cash flow: kto którą metodę woła i dlaczego

Rozpiska zmierzona na kodzie **2026-12-28**, zestawiona z tym, co deklarują specyfikacje 04, 08, 11,
12 i 13. Powstała po to, żeby podział `CashFlowModuleApi` na węższe interfejsy nie był zgadywaniem
(zadania **X10**, **T13**).

Mierzone **po polu kontraktu**, nie po nazwie metody — pierwszy pomiar szukał `.exists(` w całym
repo i złapał `cacheService.exists` w `bank-data-adapter`, z czego wyszedł fałszywy wniosek, że
`exists` przeżywa X4. Nie przeżywa.

## Jedno zdanie, które porządkuje całość

**Writer jest jedynym modułem, który do cash flow pisze. Conductor i staging tylko czytają.** To nie
jest obserwacja o dzisiejszym kodzie — to jest architektura, bo **wszystkie trzy planowane metody
kontraktu** (`confirmBalance`, `deleteImported`, i prawdopodobnie `recategorize`) też lądują na
writerze. Podział interfejsu jest więc zapisaniem tej granicy w typach, a nie wygodą testów.

## Metody istniejące

### `skeletonOf(CashFlowId) → CashFlowSkeletonView`

| konsument | miejsce | po co |
|---|---|---|
| ingestion-conductor | `StartIngestionCommandHandler:78` | **dwa pytania jednym wywołaniem**: czy cash flow istnieje (metoda rzuca `CashFlowNotFoundException`, oba transporty też) i czy nie jest zamknięty (`isClosed`). Dalej `isInSetup()` decyduje, czy wolno drugą aktywną sesję — poza SETUP nachodzące sesje przestają być groźne, bo nikt nie wycofuje hurtem |
| ingestion-staging | `ValidateRowsService:77` | `importWindow()` to jedyne źródło dat, które cash flow przyjmie, a `isOpen()` przełącza tryb walidacji |
| recurring-rules | `CashFlowCategoryValidator:44` | czy kategoria reguły istnieje w tym cash flow |
| ~~bank-data-ingestion~~ | 7 klas | ginie w X4 |

Własność, która to umożliwia: **skeleton odpowiada tak samo dla cash flow z czteroletnią historią i
dla utworzonego minutę temu.** To czyni go dość tanim, żeby pobrać go dla jednego boola — i to jest
powód, dla którego `alreadyImported` jest osobną metodą, a nie polem w skeletonie.

Po X4: **trzej konsumenci w trzech modułach** → `CashFlowSkeletonModuleApi`.

### `alreadyImported(CashFlowId) → ImportedTransactions`

| konsument | miejsce | po co |
|---|---|---|
| ingestion-staging | `ValidateRowsService:81` | karmi `RowValidator`, który oznacza wiersz jako `DUPLICATE` — a to trzyma go **poza importem**, zamiast pozwolić agregatowi odmówić po cichu później |
| ~~bank-data-ingestion~~ | 3 klasy | ginie w X4 |

Po X4: **jeden konsument** → `CashFlowImportQueryModuleApi`.

**Dług wobec specyfikacji 13:** wysoka woda (data ostatniej zaimportowanej transakcji) miała liczyć
się z `ImportedTransaction.paidDate` — „bez dodatkowego żądania, bez nowej kolumny, bez zmiany
kontraktu". **X10 ③ skasowało ten rekord**, bo miał trzy nieczytane pola; nieczytane przez dzisiejszych
konsumentów, ale nie przez **S18** i **S20**. Najtańsza naprawa to jeden skalar `latestPaidDate` na
`ImportedTransactions`, liczony przez producenta z dokumentu, który i tak pobiera.

### `createCategory(...)` i `importHistorical(...)`

| konsument | miejsce | po co |
|---|---|---|
| ingestion-cashflow-writer | `ProvisionCategoriesService:72` | kategorie muszą istnieć, zanim wejdzie wiersz |
| ingestion-cashflow-writer | `ImportRowsService:86` | wiersz po wierszu, z `toCashChange` jako jedynym w projekcie tłumaczeniem wiersza na język cash flow |
| ~~bank-data-ingestion~~ | 3 + 1 klasa | ginie w X4 |

Po X4: **jeden konsument na obie** → `CashFlowImportModuleApi`.

### `rollbackImport(CashFlowId, boolean) → RollbackResult`

| konsument | miejsce | po co |
|---|---|---|
| ~~bank-data-ingestion~~ | `RollbackImportJobCommandHandler:68` | jedno żądanie, a liczniki są serwera — port, który to zastąpił, czytał stan, kasował, czytał znowu i odejmował: pięć żądań i zły wynik, gdy coś się w międzyczasie zmieniło |

Po X4: **zero konsumentów**, aż do **W2/Z3**. Wtedy wraca jako krok 4 writera
(`onCompensateImport`, specyfikacja 08), zawsze pod warunkiem `skeletonOf().isInSetup()` —
poza SETUP odmowa z powodem `ATTESTED`, bo ta metoda kasuje *wszystko, co import wniósł do cash
flow*, więc w OPEN zabrałaby dane z poprzednich miesięcy.

### `exists(CashFlowId) → boolean`

| konsument | miejsce | po co |
|---|---|---|
| ~~bank-data-ingestion~~ | `AcceptClassificationCommandHandler`, `ConfigureCategoryMappingCommandHandler` | oba robią `if (!exists) throw new CashFlowNotFoundException(...)` |

✅ **USUNIĘTE 2026-12-28, i nie czekało na X4.**

To było **dokładnie to, co `skeletonOf` robi samo**. Javadoc uzasadniał osobną metodę tym, że kazanie
wołającym pobrać skeleton „byłoby proszeniem o dane po to, by je wyrzucić". **Zmierzone — nieprawda w
obu transportach:**

| | `exists` | `skeletonOf` |
|---|---|---|
| in-process | `repository.findById(id).isPresent()` | `repository.findById(id).orElseThrow(...)` |
| HTTP | `fetch(cashFlowId).isPresent()` | **ten sam** `fetch(cashFlowId)`, ten sam GET |

Dane były pobierane tak czy inaczej; `exists` wyrzucało ten sam payload, tylko o warstwę głębiej.
Jedyny realny koszt zamiennika to zbudowanie widoku ze snapshotu już w pamięci.

**Semantyka nie jest jednak tożsama, i to był właściwy przedmiot analizy.** `exists` odpowiada
„dokument jest", a `skeletonOf` — „dokument jest **i daje się opisać**": dereferencje rachunku i waluty
oraz `requireNonNull` na pięciu polach widoku mogą rzucić tam, gdzie `exists` odpowiadało `true`.
Osiągalność sprawdzona: rachunek jest obowiązkowy w obu komendach tworzących i waliduje IBAN,
`status` jest zawsze ustawiany, a **v1 już dziś woła `skeletonOf` na tych samych cash flow w siedmiu
innych handlerach** — w tym w `StageTransactionsCommandHandler`, bez którego sesja stagingu nie może
istnieć, więc dla accept-ai `skeletonOf` z definicji już się udał.

**Kolejność miała znaczenie: najpierw test, potem podmiana.** Ten strażnik nie miał żadnego pokrycia —
`BankDataIngestionErrorHandlingTest` sprawdzał brak sesji, zadania i mapowania, ale nie brak cash flow.
Dopisane dwa przypadki 404 (`shouldReturn404WhenConfiguringMappingsForUnknownCashFlow`,
`shouldReturn404WhenAcceptingAiForUnknownCashFlow`, ten drugi pinuje też **kolejność** sprawdzeń na
accept-ai), przeszły z `exists`, i przeszły po podmianie. Gdyby odwrotnie, jedynym dowodem byłoby
przeczytanie kodu.

**Kaskada:** po podmianie `ConfigureCategoryMappingCommandHandler` używa wyłącznie `skeletonOf`, a
`AcceptClassificationCommandHandler` — `skeletonOf` plus `createCategory`, więc **oba zeszły z
kompozytu** na wąskie interfejsy. `CashFlowModuleApi` został z **jedną własną metodą**
(`rollbackImport`, jeden wołający, też v1).

### `appendExpected` / `deleteExpected` / `countCashChangesByStatus`

| konsument | miejsce | po co |
|---|---|---|
| recurring-rules | `RecurringRuleExecutor:88` | reguła generuje oczekiwane zmiany kasowe, atomowo, z id-kami w odpowiedzi |
| recurring-rules | `RecurringRuleExecutor:129` | kasowanie tego, co reguła wygenerowała, po `sourceRuleId` |
| recurring-rules | `PreviewDeleteImpactQueryHandler:90` | podgląd skutków usunięcia reguły, w rozbiciu na statusy |

**Żaden moduł ingestion nie dotyka tej trójki, dziś ani w projekcie.** Jeden konsument, trzy klasy
→ `CashFlowExpectedApi`.

## Metody planowane — i to one przesądzają o kształcie podziału

| metoda | zadanie | konsument wg projektu | po co |
|---|---|---|---|
| `confirmBalance(cashFlowId, asOf, declared, createAdjustment)` | **X9** | ingestion-cashflow-writer, krok 3 (specyfikacja 08) | kontrola zgodności z bankiem po **każdym** wgraniu. Porównanie robi **cash flow** (`CashFlow.calculateCurrentBalance`), nie writer — konsument, który dostanie samą liczbę, zacznie sam poprawiać różnicę, a to utrwala błąd zamiast go pokazać. Wyrównanie powstaje tylko gdy `createAdjustment` |
| `deleteImported(cashFlowId, ids)` | **X2** | ingestion-cashflow-writer, kompensacja | sesja zna `importedCashChangeIds`, więc wycofuje dokładnie swoje wiersze zamiast całego importu cash flow. Jedyna droga kompensacji w trybie OPEN, gdzie `rollbackImport` jest zabroniony |
| `recategorize(id, cashChangeId, category)` + wariant zbiorczy | **X1** | **nierozstrzygnięte** — otwarte pytanie nr 3 specyfikacji 12: czy przegląd prowizorycznych kategorii żyje w ingestion (lista z sesji) czy w cash flow (lista transakcji z flagą) | dziś zaimportowanej transakcji **nie da się przekategoryzować żadną istniejącą drogą**, a dwie z czterech prób kończą się ciszą, nie błędem. Wariant zbiorczy jest konieczny: specyfikacja 13 mierzy 147 żądań przy pojedynczym |

Z tego wynika docelowy kształt: `CashFlowImportModuleApi` rośnie do **pięciu metod i jednego konsumenta**
(`createCategory`, `importHistorical`, `rollbackImport`, `confirmBalance`, `deleteImported`). To nie
jest interfejs „zbierający resztę" — to jest cała strona zapisu, należąca do jedynego modułu, który
ma prawo pisać.

## Podsumowanie: macierz po X4

| metoda | conductor | staging | writer | recurring-rules | interfejs |
|---|---|---|---|---|---|
| `skeletonOf` | ✅ | ✅ | (po W2) | ✅ | `CashFlowSkeletonModuleApi` |
| `alreadyImported` | — | ✅ | — | — | `CashFlowImportQueryModuleApi` |
| `createCategory` | — | — | ✅ | — | `CashFlowImportModuleApi` |
| `importHistorical` | — | — | ✅ | — | `CashFlowImportModuleApi` |
| `rollbackImport` | — | — | po W2 | — | `CashFlowImportModuleApi` |
| `confirmBalance` (X9) | — | — | ✅ | — | `CashFlowImportModuleApi` |
| `deleteImported` (X2) | — | — | ✅ | — | `CashFlowImportModuleApi` |
| `recategorize` (X1) | ? | ? | ? | — | nierozstrzygnięte |
| `appendExpected` | — | — | — | ✅ | `CashFlowExpectedApi` |
| `deleteExpected` | — | — | — | ✅ | `CashFlowExpectedApi` |
| `countCashChangesByStatus` | — | — | — | ✅ | `CashFlowExpectedApi` |
| `exists` | — | — | — | — | **kasowane** |

Średnia na konsumenta: **conductor 1, staging 2, writer 5, recurring-rules 4** — przy kontrakcie,
który ma dziś dziewięć metod i każdemu pokazuje wszystkie dziewięć. Stąd 47 linii
`UnsupportedOperationException` w sześciu atrapach trzech modułów.
