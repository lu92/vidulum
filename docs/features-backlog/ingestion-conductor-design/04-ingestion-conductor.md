# 04 · `vidulum-ingestion-conductor`

**Rola:** właściciel sagi i **jedynego rekordu procesu**. Decyduje, co jest następnym krokiem, komu
go zlecić, kiedy zapytać człowieka, a kiedy odpowiedzieć sobie samemu. Nie wykonuje żadnej pracy
merytorycznej — nie waliduje wierszy, nie rozstrzyga kategorii, nie pisze do cash flow.

**Posiada danych:** `ingestion_sessions` — i jest jej **jedynym piszącym**.

**Zależności (`pom.xml`):**

```xml
<dependency>vidulum-shared-kernel</dependency>
<dependency>vidulum-ingestion-conductor-api</dependency>   <!-- własny protokół -->
<dependency>vidulum-ingestion-canonical</dependency>
<dependency>vidulum-ingestion-intake</dependency>          <!-- parser, in-process, liść -->
<dependency>vidulum-cashflow-api</dependency>              <!-- TYLKO do czytania: skeletonOf (exists usunięte 2026-12-28) -->
<dependency>vidulum-ingestion-staging-api</dependency>     <!-- TYLKO do czytania: podgląd wierszy w GET -->

<dependency>spring-boot-starter-data-mongodb</dependency>  <!-- persystuje sesję -->
<dependency>spring-boot-starter-webmvc</dependency>        <!-- ma endpointy /api/v2/ingestion -->
<dependency>spring-boot-starter-validation</dependency>
<dependency>spring-boot-starter-security</dependency>      <!-- userId z JWT, nigdy z body -->
<dependency>spring-boot-starter-classic</dependency>
<dependency>spring-boot-jackson2</dependency>
<dependency>spring-kafka</dependency>                      <!-- wysyła komendy, czyta odpowiedzi -->
```

**Czego w tym pomie nie ma i to jest wymowne:** żadnego workera, żadnego
`vidulum-bank-data-ai-categorization-api`, żadnego `spring-ai`. Conductor nie wie, kto klasyfikuje.

## Co moduł zawiera

```
ingestion_conductor/
├── IngestionRestController                 /api/v2/ingestion — 5 endpointów
├── IngestionDto                            DTO wejścia i widoku sesji
├── saga/
│   ├── IngestionSaga                       CZYSTA funkcja: (faza, StepReply, polityka) → NextAction
│   ├── SagaInstructions                    co niesie polecenie kroku + skąd bierze się jego id
│   ├── NextAction                          sealed: Dispatch | Ask | Finish | Compensate | Fail | Ignore
│   ├── StepDispatcher                      interfejs; KafkaStepDispatcher | InProcessStepDispatcher
│   ├── StepReplyListener                   implements StepReplyHandler, @KafkaListener
│   └── IngestionRecoveryScheduler          kroki bez odpowiedzi po deadline
├── policy/
│   ├── AutonomyPolicy                      wartość: progi, maxQuestions, TTL, fallback, poziom
│   ├── MaterialityFilter                   kandydaci → pytania + auto-rozstrzygnięcia
│   └── OpenGroupRecords                    wejście filtra: zapis sesji, a gdy go brak — z odpowiedzi
├── domain/
│   ├── IngestionSession                    agregat (record + metody przejść)
│   ├── IngestionPhase, StepRecord, GroupRecord, DecisionRecord, Compensations, Failure
│   └── IngestionSessionRepository          interfejs domenowy
├── infrastructure/
│   ├── IngestionSessionMongoRepository, IngestionSessionRepositoryImpl
│   ├── entity/IngestionSessionEntity       @Document + @Version
│   ├── IngestionSessionDataCleaner         remove(), NIE dropCollection
│   └── IngestionKafkaConfig                13 topiców, producent, konsument odpowiedzi (DLQ → W4)
├── app/commands/…                          6 komend CQRS
└── app/queries/…                           2 zapytania
```

## Kontrakt — HTTP

| metoda | adres | wejście | odpowiedź |
|---|---|---|---|
| POST | `/api/v2/ingestion` | multipart: `file`, `cashFlowId`, `transformationId?`, `policy?` | **202** `IngestionSessionJson` (faza `PARSED`) |
| GET | `/api/v2/ingestion/{sessionId}` | — | `IngestionSessionJson` — pełny stan |
| GET | `/api/v2/ingestion?cashFlowId=` | — | lista skrótów sesji |
| GET | `/api/v2/ingestion/{sessionId}/rows?status=` | — | wiersze sesji, stronicowo (przez `staging-api`) |
| POST | `/api/v2/ingestion/{sessionId}/decisions` | `[{decisionId, action, category, parent?, remember}]` | `IngestionSessionJson` — **nowy stan w tej samej odpowiedzi** |
| POST | `/api/v2/ingestion/{sessionId}/balance` | `{asOf, declaredBalance, createAdjustment}` | `IngestionSessionJson` z `balanceCheck` — różnicą i kandydatami |
| POST | `/api/v2/ingestion/{sessionId}/compensate` | `{reason}` | `IngestionSessionJson` (faza `COMPENSATED`) |

`userId` pochodzi z JWT, nigdy z body — jak w `/exchange-connection`. Sesja innego użytkownika
odpowiada **404, nie 403** (ta sama konwencja).

## Kontrakt — komendy i zapytania CQRS

```java
// komendy
record StartIngestionCommand(CashFlowId cashFlowId, UserId owner, byte[] csv,
                             String fileName, String transformationId,
                             AutonomyPolicy policy) implements Command {}
record RecordStepReplyCommand(StepReply reply) implements Command {}
record AnswerDecisionsCommand(SessionId sessionId, UserId answeredBy,
                              List<DecisionAnswer> answers) implements Command {}
record AutoResolveExpiredDecisionsCommand() implements Command {}        // z harmonogramu
record ConfirmBalance(SessionId sessionId, LocalDate asOf, Money declaredBalance,
                             boolean createAdjustment) implements Command {}
record CompensateIngestionCommand(SessionId sessionId, String reason) implements Command {}
record ResumeStalledStepsCommand() implements Command {}                 // z harmonogramu

// zapytania
record GetIngestionSessionQuery(SessionId sessionId) implements Query {}
record ListIngestionSessionsQuery(CashFlowId cashFlowId) implements Query {}
```

## Kontrakt — saga jako czysta funkcja

```java
/**
 * Bez repozytorium, bez Kafki, bez zegara w polu. To jest cała decyzyjność procesu
 * i dlatego da się ją przetestować tabelą, a nie scenariuszem z Dockerem.
 */
public final class IngestionSaga {
    public NextAction next(IngestionSession session, StepReply reply, Instant now);
    public NextAction start(IngestionSession session, Instant now);
}

public sealed interface NextAction
        permits Dispatch, Ask, Finish, Compensate, Fail, Ignore {}

record Dispatch(SagaInstruction command) implements NextAction {}
record Ask(List<DecisionRequest> requests, List<AutoResolved> autoResolved) implements NextAction {}
record Finish(IngestionPhase terminalPhase) implements NextAction {}
record Compensate(List<SagaInstruction> chain) implements NextAction {}   // UNIMPORT → UNLEARN → DISCARD
record Fail(Failure failure) implements NextAction {}
record Ignore(String reason) implements NextAction {}                 // duplikat, spóźniona odpowiedź
```

## Katalog kluczy konfiguracyjnych (K13)

Wszystkie nastawy rodziny w jednym miejscu, z domyślną obok. Źródłem prawdy jest
`IngestionProperties` (`@ConfigurationProperties("vidulum.ingestion")`); ta tabela ma się z nim
zgadzać, a `IngestionPropertiesDefaultsTest` pilnuje, że domyślne w katalogu są tymi, których kod
naprawdę używa.

**Czego tu nie ma i dlaczego: `application.yml`.** Boot wiąże domyślne zadeklarowane w kodzie, gdy
klucza brakuje, więc yml pozostaje listą tego, co **ten deployment zmienia**, a nie kopią katalogu.
Powód jest w tym repo zmierzony: property, którego nikt nie ustawiał, z `matchIfMissing = true` na
adapterze HTTP kazało aplikacji tworzyć kategorie przez własne endpointy po pętli zwrotnej — a każdy
test to nadpisywał, więc nikt nie zauważył. Domyślna, która żyje w jednym miejscu, nie może się z sobą
nie zgadzać.

| klucz | typ | domyślna | kto czyta |
|---|---|---|---|
| `vidulum.ingestion.step.transport` | `String` | `in-process` | `StepTransportConfig`, `StepReplyTransportConfig` |
| `vidulum.ingestion.step.partitions` | `int` | `1` | `IngestionKafkaConfig` |
| `vidulum.ingestion.step.replicas` | `short` | `1` | `IngestionKafkaConfig` |
| `vidulum.ingestion.step.retention` | `Duration` | `PT168H` | — *(do podłączenia, S12 zostawiło to otwarte)* |
| `vidulum.ingestion.step.max-attempts` | `int` | `3` | ✅ `StepFailurePolicy` przez `IngestionConductorConfig` |
| `vidulum.ingestion.step.timeout` | `Duration` | `PT5M` | ✅ `StepFailurePolicy` (deadline kroku, W3) |
| `vidulum.ingestion.step.progress-every` | `int` | `50` | ⛔ stała w `SagaInstructions` |
| `vidulum.ingestion.step.chunk-size` | `int` | `100` | ⛔ stała w `SagaInstructions` (M6) |
| `vidulum.ingestion.rows.ttl` | `Duration` | `PT24H` | ✅ `ValidateRowsService` przez `@Value` |
| `vidulum.ingestion.rows.page-size` | `int` | `100` | ⛔ stała w `ImportRowsService` |
| `vidulum.ingestion.session.retention` | `Duration` | `PT2160H` | ⛔ brak czytelnika (W6) |
| `vidulum.ingestion.session.rollback-window` | `Duration` | `PT1H` | ✅ `StepFailurePolicy` |
| `vidulum.ingestion.policy.auto-accept-confidence` | `int` | `90` | ⛔ literał w `AutonomyPolicy.recommended()` |
| `vidulum.ingestion.policy.ask-confidence-floor` | `int` | `50` | ⛔ literał w `AutonomyPolicy.recommended()` |
| `vidulum.ingestion.policy.ask-only-top-share-of-value` | `double` | `0.90` | ⛔ literał w `AutonomyPolicy.recommended()` |
| `vidulum.ingestion.policy.max-questions` | `int` | `7` | ⛔ literał w `AutonomyPolicy.recommended()` |
| `vidulum.ingestion.policy.decision-ttl` | `Duration` | `PT24H` | ⛔ literał w `AutonomyPolicy.recommended()` |

### ✅ znaczy „ustawienie tego klucza zmienia zachowanie", ⛔ znaczy „jeszcze nie"

**Ta kolumna była raz nieprawdziwa i to jest powód, dla którego ma teraz znaczniki.** Pierwsze podejście do
K13 wymieniało tu klasy, które czytają **stałe**, nie klucze — a `IngestionProperties` nie był nawet beanem.
Katalog opisywał nazwy, których nic nie używało, i zadanie zostało odhaczone. **Punkt „tabela klucz → kto
czyta" jest spełniony dopiero wtedy, gdy ta kolumna jest prawdziwa.**

Siedem kluczy jest podłączonych; `ConfiguredSagaTest` dowodzi tego przez kontekst, nie przez wiązanie w
izolacji — sabotaż (powrót beana do `new IngestionSaga()`) wywala 3 z 4 jego przypadków.

**Pięć czeka, każdy z własnego powodu, i żaden nie jest przeoczeniem:**

- `step.progress-every`, `step.chunk-size`, `rows.page-size` — stałe w **statycznych** metodach
  (`SagaInstructions.forStep`, `ImportRowsService`). Podłączenie wymaga, by przestały być statyczne, co
  jest zmianą kształtu tych klas, nie konfiguracji. **M6** i tak je rusza
- `session.retention` — nie ma czytelnika, bo nie ma jeszcze kasowania sesji (**W6**)
- `policy.*` — pięć literałów w `AutonomyPolicy.recommended()`. Polityka jest w **domenie**, właściwości w
  **infrastrukturze**, więc podłączenie znaczy: kontroler i handler podają skonfigurowane progi przy
  budowaniu polityki. Robota na pół godziny, ale dotyka ścieżki, którą **S8** przepisuje

**Dlaczego katalog jest w conductorze, choć nazywa klucze staging i writera.** `ingestion-staging` nie
zależy od `ingestion-conductor`, tylko od jego kontraktu — i tak ma być. Nazwa property jest więc
**kontraktem tekstowym**, nie wspólną klasą: staging czyta `vidulum.ingestion.rows.ttl` przez `@Value`, po
nazwie. To ten sam wzorzec, którym repo dzieli słownik klasyfikacji między adapter i ingestion — wspólny typ
Javy byłby wygodą udającą zależność.

**Dlaczego progi polityki stoją w dwóch miejscach.** `AutonomyPolicy` jest w domenie, `IngestionProperties`
w infrastrukturze — polityka nie może czytać właściwości bez odwrócenia kierunku, na którym ta rodzina
stoi. Liczby są więc zapisane dwa razy celowo, a duplikacja jest unieszkodliwiona tak, jak repo robi to
już z inną: `TransactionClassificationVocabularyTest` pilnuje słownika dzielonego przez granicę tekstową.
**Duplikacja przez granicę wymaga testu, nie modułu.**

## Scenariusze testowe

### A. `IngestionSaga` — poziom unit, tabela przejść

| test | given → then |
|---|---|
| `shouldDispatchValidateAfterParse` | faza `PARSED` → `Dispatch(ValidateRows)` |
| `shouldDispatchResolvePassOneAfterValidate` | `RowsValidated` → `Dispatch(ResolveCategories(pass=1))` |
| `shouldSkipClassifyWhenNothingIsOpen` | `CategoriesResolved(open=[])` → `Dispatch(ApplyResolution)`, **bez** `CLASSIFY` |
| `shouldDispatchClassifyOnlyForOpenGroups` | `open=29` z 38 → komenda nosi dokładnie 29 grup |
| `shouldDispatchResolvePassTwoAfterClassify` | `GroupsClassified` → `Dispatch(ResolveCategories(pass=2, suggestions=29))` |
| `shouldSkipClassifyWhenItAlreadyFailed` | `StepReply(CLASSIFY, FAILED)` po `maxAttempts` → `Dispatch(ResolveCategories(pass=2, suggestions=[]))`, **nie** `Fail` |
| `shouldAskWhenOpenGroupsRemainAfterPassTwo` | `open=8`, polityka `REVIEW_MATERIAL` → `Ask(5 pytań, 3 auto)` |
| `shouldNeverAskInAutopilot` | ta sama sytuacja, `AUTOPILOT` → `Dispatch(ApplyResolution)`, `decisions` puste |
| `shouldAskAboutEverythingInReviewAll` | `REVIEW_ALL` → `Ask(8, 0)` |
| `shouldDispatchLearnBeforeApplyingResolution` | odpowiedzi usera z `remember=true` → `Dispatch(LearnDecisions)`, a `APPLY_RESOLUTION` dopiero po `DecisionsLearned` |
| `shouldDispatchProvisionBeforeImport` | `ResolutionApplied` → `Dispatch(ProvisionCategories)` |
| `shouldNotImportWhenProvisioningFailed` | `StepReply(PROVISION_CATEGORIES, FAILED)` → `Compensate`, **nigdy** `Dispatch(ImportRows)` |
| `shouldConfirmBalanceWithoutAskingWhenStatementCarriesIt` | plik z kolumną salda → `Dispatch(ConfirmBalance(source=FROM_STATEMENT))` **bez** pytania ownera |
| `shouldAskForBalanceOnlyWhenStatementDoesNotCarryIt` | plik bez kolumny salda → sesja zostaje w `IMPORTED` z `balanceCheck == null` i `source = DECLARED_BY_OWNER`; `asOf` = data ostatniej operacji **w pliku**. **Bez nowej fazy** — import się skończył i pieniądze są w cash flow, więc oczekiwanie na sumę kontrolną nie może wyglądać jak niedokończony import |
| `shouldNeverCreateAnAdjustmentWithoutConsent` | różnica ≠ 0 i `createAdjustment=false` → `balanceCheck` zapisany, `adjustmentCashChangeId` **null**, zero zapisów do cash flow |
| `shouldFinishImportedWhenNothingFailed` | `RowsImported(failed=[])` → `Finish(IMPORTED)` |
| `shouldFinishPartiallyImportedWhenSomeRowsFailed` | `RowsImported(failed=15)` → `Finish(PARTIALLY_IMPORTED)` |
| `shouldRejectWithoutRetryWhenCashFlowRefuses` | `StepReply(REJECTED, CASHFLOW_CLOSED)` → `Fail`, zero ponowień |
| `shouldRetryRetryableFailureUntilMaxAttempts` | `FAILED(retryable=true)` × 3 przy `maxAttempts=3` → `Dispatch` z `attempt+1`, a po trzeciej `Compensate` |
| `shouldIgnoreDuplicateReply` | ten sam `instructionId` drugi raz → `Ignore` |
| `shouldIgnoreReplyForStaleStepId` | odpowiedź `RESOLVE` z `stepId` z passu 1, gdy trwa pass 2 → `Ignore` |
| `shouldIgnoreReplyForUnknownSession` | `sessionId` nieistniejący → `Ignore`, bez wyjątku |
| `shouldCoverEveryPhaseAndStatusCombination` | **parametryzowany po `IngestionPhase.values()` × `StepStatus.values()`** → żadna kombinacja nie zwraca `null` ani nie rzuca |

Ostatni test jest tym, który ma wartość za dziesięć poprzednich: trzy równoległe maszyny stanów
dzisiejszego modułu rozjeżdżają się dokładnie w kombinacjach, których nikt nie wypisał.

### B. `MaterialityFilter` i `AutonomyPolicy` — poziom unit

| test | given → then |
|---|---|
| `shouldAskAboutGroupsCoveringNinetyPercentOfValue` | 8 kandydatów o udziałach 0.36/0.17/0.12/0.09/0.08/0.04/0.02/0.01 → pytania o pierwszych **5**, reszta `IMMATERIAL` |
| `shouldRespectMaxQuestions` | 20 kandydatów po 0.05 → dokładnie `maxQuestions` pytań, choć pokrycie < 90 % |
| `shouldNotAskBelowConfidenceFloor` | sugestia 40 % → `FALLBACK` + `provisional`, **nie** pytanie |
| `shouldNotAskAtOrAboveAutoAccept` | sugestia 90 % → auto, 89 % → kandydat (granica zamrożona testem) |
| `shouldPreferHigherValueWhenSharesTie` | dwie grupy o równym udziale → stabilna kolejność (po `rowCount`, potem po kluczu) — bez niedeterminizmu w UI |
| `shouldRecordWhyEachGroupWasNotAsked` | po filtrze każda nieprzepytana grupa ma `AutoResolveReason` ∈ {IMMATERIAL, LOW_CONFIDENCE} |

### C. `IngestionSession` — poziom unit (agregat)

| test | given → then |
|---|---|
| `shouldNeverClearFailureOnceRecorded` | `fail(...)` → `compensate(...)` → `failure` **nadal obecne** (dzisiejszy `failImport()` zeruje `importJobId` dokładnie w tym momencie) |
| `shouldKeepStepHistoryAcrossRetries` | trzy próby `IMPORT` → trzy `StepRecord`, nie nadpisany jeden |
| `shouldRecordBothResolvePassesSeparately` | `RESOLVE` ① i ② → dwa `StepRecord` o różnych `stepId` |
| `shouldRefuseAnswerForClosedDecision` | odpowiedź na już auto-rozstrzygniętą decyzję → `BusinessException`, decyzja bez zmian |
| `shouldApplyRecommendationAtTtl` | zegar przesunięty za `autoResolveAt` → `recommended` zastosowane, `autoResolved == TTL` |
| `shouldRefuseCompensationAfterTerminalPhase` | faza `COMPENSATED` → kolejna kompensacja odrzucona |
| `shouldComputeCountersFromRepliesOnly` | ustawione z trzech odpowiedzi → `counters` zgodne całoobiektowo |
| `shouldExposeOneStatusNotThree` | test strukturalny, refleksyjny → brak drugiego pola statusu w encji sesji |

### D. Component — prawdziwy handler + `InMemoryIngestionSessionRepository`

| test | given → then |
|---|---|
| `shouldStartSessionAndDispatchValidate` | 402 wiersze → sesja `PARSED` zapisana, `StepDispatcher` dostał `ValidateRows` z 402 wierszami; asercja **całoobiektowa** (konstruktor, nie builder) |
| `shouldAnswerFourOhFourWhenCashFlowDoesNotExist` | `skeletonOf` rzuca `CashFlowNotFoundException` z `cashflow-api`, **sesja nie powstaje** |
| `shouldRefuseWhenCashFlowIsClosed` | skeleton `CLOSED` → `BusinessException(CASHFLOW_CLOSED)`, sesja nie powstaje |
| `shouldReturnTheSameSessionForTheSameFile` | ten sam plik dwa razy → ten sam `sessionId`, jedna sesja, jedna komenda `VALIDATE` |
| `shouldRefuseSecondConcurrentSessionInSetup` | istnieje sesja niekończowa dla tego cash flow w SETUP → **409** (strażnik luki z §25 dokumentu nadrzędnego) |
| `shouldAllowSecondSessionWhenFirstIsTerminal` | pierwsza `COMPENSATED` → druga startuje |
| `shouldPersistDecisionsAndDispatchLearn` | 5 odpowiedzi → `decisions[].answer/answeredBy/answeredAt` zapisane, `LearnDecisions` wysłana, faza `RESOLVED` |
| `shouldReturnNewStateInTheSameHttpResponse` | component test na kontrolerze → ciało odpowiedzi `POST /decisions` **nie zawiera** `AWAITING_DECISION` |
| `shouldResumeStepWithTheSameCommandId` | krok `IMPORT` bez odpowiedzi po `deadline` → ten sam `instructionId`, `attempt+1` |
| `shouldCompensateInOrder` | `PARTIALLY_IMPORTED` → `UNIMPORT`, po odpowiedzi `UNLEARN`, potem `DISCARD_ROWS` — kolejność zamrożona |
| `shouldRefuseCompensationWhenCashFlowLeftSetup` | skeleton `OPEN` → odmowa z powodem `ATTESTED`, nic nie wysłane |
| `shouldSerialiseSessionViewWholeObject` | `IngestionSessionJson` → `usingRecursiveComparison` z obiektem z konstruktora; czas z wstrzykniętego `Clock`, zero pól ignorowanych |

### E. Czego **nie** testujemy na tym poziomie

| rzecz | gdzie | dlaczego |
|---|---|---|
| czy komenda naprawdę dotarła na topic | 09 integration | `StepDispatcher` jest tu atrapą — i to jest cel |
| TTL, indeksy, `@Version` jako realny konflikt | 09 integration | adnotacja nie dowodzi indeksu (CLAUDE.md) |
| 404 jako **kod HTTP** | 09 integration | tu dowodzimy wyjątku, tam odwzorowania |
| DLQ, wiadomość trująca | 09 integration | wymaga brokera |

**Czas wykonania modułu:** cel < 5 s, bez Dockera — tak jak `vidulum-cashflow` robi dziś 96 testów
w 5 sekundach.

## Reguły architektoniczne (sprawdzane w 09)

1. Nic w tym module nie zależy od **implementacji** żadnego workera (`ingestion-staging`,
   `-classification`, `-category-resolution`, `-cashflow-writer`). Jedyna dozwolona krawędź to
   `ingestion-staging-api` (R), użyta wyłącznie w zapytaniu podglądu wierszy.
2. Nic nie zależy od `bank_data_ai_categorization` ani od `spring-ai` — **conductor nie wie o AI**.
3. Z `cashflow-api` używa **wyłącznie** `skeletonOf`; `createCategory`,
   `importHistorical`, `rollbackImport` są zakazane — to robota writera (reguła na poziomie wywołań
   metod, nie pakietów).
4. `IngestionSaga` nie zależy od Springa, Mongo ani Kafki.
