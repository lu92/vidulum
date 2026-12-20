package com.multi.vidulum.ingestion_conductor.api;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.reflections.Reflections;
import org.reflections.scanners.Scanners;

import com.multi.vidulum.ingestion_conductor.api.saga.SagaInstruction;
import com.multi.vidulum.ingestion_conductor.api.saga.SagaInstructionHandler;
import com.multi.vidulum.ingestion_conductor.api.saga.StepReplyHandler;
import com.multi.vidulum.shared.ddd.event.IntegrationEvent;
import com.multi.vidulum.shared.module.ModuleEventHandler;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The protocol checked against itself.
 *
 * <p>Reflective rather than hand-written, because the thing worth pinning is the <i>shape</i>: that
 * every step has exactly one socket, that no two sockets share a topic, that no envelope is a
 * {@code Map<String, String>}. A hand-written list of twelve would have to be updated by the same
 * person who forgot to update the thing it checks.
 */
@DisplayName("The step protocol agrees with itself")
class StepProtocolContractTest {

    private static final String PACKAGE = "com.multi.vidulum.ingestion_conductor.api";
    private static final Pattern COMMAND_TOPIC = Pattern.compile("ingestion\\.cmd\\.[a-z-]+");

    private static final Reflections REFLECTIONS =
            new Reflections(PACKAGE, Scanners.SubTypes, Scanners.TypesAnnotated);

    private static Set<Class<? extends SagaInstruction>> instructions() {
        return REFLECTIONS.getSubTypesOf(SagaInstruction.class);
    }

    /**
     * The sockets, which is not the same set as "everything under {@link ModuleEventHandler}".
     *
     * <p>{@link SagaInstructionHandler} is itself a subtype and declares no method, which is exactly
     * what makes it a marker - so a socket is identified by having something to answer rather than by
     * the suffix of its name.
     */
    private static Set<Class<? extends ModuleEventHandler>> handlers() {
        return REFLECTIONS.getSubTypesOf(ModuleEventHandler.class).stream()
                .filter(handler -> handler.getDeclaredMethods().length > 0)
                .collect(Collectors.toCollection(java.util.LinkedHashSet::new));
    }

    /**
     * Every instruction socket carries the saga marker, and the reply socket does not.
     *
     * <p>The two point opposite ways - twelve workers accepting instructions, one conductor accepting
     * answers - so one marker over both would make the direction of the arrow unreadable. This is the
     * assertion that keeps a thirteenth socket from being added without saying which kind it is.
     */
    @Test
    void everyInstructionSocketCarriesTheSagaMarkerAndTheReplySocketDoesNot() {
        List<Class<?>> instructionSockets = handlers().stream()
                .filter(Class::isInterface)
                .filter(handler -> declaredStepOf(handler) != null)
                .collect(Collectors.toList());

        assertThat(instructionSockets).isNotEmpty().allSatisfy(socket ->
                assertThat(SagaInstructionHandler.class.isAssignableFrom(socket))
                        .withFailMessage("%s answers a SagaInstruction and must extend "
                                + "SagaInstructionHandler", socket.getSimpleName())
                        .isTrue());

        assertThat(SagaInstructionHandler.class.isAssignableFrom(StepReplyHandler.class))
                .withFailMessage("StepReplyHandler points the other way and must not carry the marker")
                .isFalse();
    }

    @Test
    void everySagaInstructionIsARecordImplementingSagaInstruction() {
        assertThat(instructions()).isNotEmpty();
        assertThat(instructions()).allSatisfy(instruction -> {
            assertThat(instruction.isRecord())
                    .withFailMessage("%s must be a record", instruction.getSimpleName()).isTrue();
            assertThat(IntegrationEvent.class.isAssignableFrom(instruction))
                    .withFailMessage("%s must be an IntegrationEvent", instruction.getSimpleName()).isTrue();
        });
    }

    /** PARSE is the exception, and it is declared as one on {@link IngestionStep}. */
    @ParameterizedTest
    @EnumSource(IngestionStep.class)
    void everyStepHasExactlyOneHandlerInterface(IngestionStep step) {
        List<Class<?>> sockets = handlers().stream()
                .filter(Class::isInterface)
                .filter(handler -> declaredStepOf(handler) == step)
                .collect(Collectors.toList());

        if (step.isDispatched()) {
            assertThat(sockets)
                    .withFailMessage("%s has %s sockets, expected exactly one", step, sockets.size())
                    .hasSize(1);
        } else {
            assertThat(sockets)
                    .withFailMessage("%s runs in process and must have no socket", step).isEmpty();
        }
    }

    @Test
    void everyHandlerDeclaresTopicAndContainerFactory() {
        assertThat(handlers()).allSatisfy(handler -> {
            assertThat(constant(handler, "TOPIC")).isNotBlank();
            assertThat(constant(handler, "CONTAINER_FACTORY")).isNotBlank();
        });
    }

    /** Two steps on one topic means a worker reading somebody else's instructions and filtering. */
    @Test
    void topicsAreUniqueAcrossHandlers() {
        List<String> topics = handlers().stream().map(h -> constant(h, "TOPIC")).toList();

        assertThat(topics).doesNotHaveDuplicates();
        assertThat(new HashSet<>(topics)).hasSize(topics.size());
    }

    @Test
    void topicsFollowTheNamingConvention() {
        assertThat(handlers()).allSatisfy(handler ->
                assertThat(constant(handler, "TOPIC"))
                        .withFailMessage("%s declares topic '%s', which is neither ingestion.cmd.* "
                                        + "nor the reply topic",
                                handler.getSimpleName(), constant(handler, "TOPIC"))
                        .matches(topic -> COMMAND_TOPIC.matcher(topic).matches()
                                || StepReply.TOPIC.equals(topic)));
    }

    /**
     * Both directions: no outcome without a step that produces it, and no step whose outcome is not
     * permitted. This is the one that would have caught three parallel state machines drifting apart.
     */
    @Test
    void stepOutcomePermitsExactlyTheOutcomesOfDeclaredSteps() {
        Set<Class<?>> permitted = Set.of(StepOutcome.class.getPermittedSubclasses());
        Set<Class<?>> mapped = new HashSet<>();
        for (IngestionStep step : IngestionStep.values()) {
            mapped.addAll(StepOutcomes.of(step));
        }

        assertThat(mapped).containsExactlyInAnyOrderElementsOf(permitted);
        assertThat(StepOutcomes.of(IngestionStep.PARSE)).isEmpty();
        assertThat(StepOutcomes.of(IngestionStep.IMPORT)).hasSize(2);
    }

    @Test
    void everyCommandDeclaresTheThreeCommonFields() {
        assertThat(instructions()).allSatisfy(instruction -> {
            List<String> components = new ArrayList<>();
            for (var component : instruction.getRecordComponents()) {
                components.add(component.getName());
            }
            assertThat(components)
                    .withFailMessage("%s is missing one of the idempotency fields: %s",
                            instruction.getSimpleName(), components)
                    .contains("sessionId", "instructionId", "attempt");
        });
    }

    /** No envelope smuggling a payload past the type system. */
    @Test
    void noCommandCarriesAnUntypedMap() {
        assertThat(instructions()).allSatisfy(instruction -> {
            for (var component : instruction.getRecordComponents()) {
                if (java.util.Map.class.isAssignableFrom(component.getType())) {
                    assertThat(component.getGenericSignature() == null
                            ? component.getGenericType().getTypeName()
                            : component.getGenericType().getTypeName())
                            .withFailMessage("%s.%s is an untyped map",
                                    instruction.getSimpleName(), component.getName())
                            .doesNotContain("java.lang.String, java.lang.String");
                }
            }
        });
    }

    private static IngestionStep declaredStepOf(Class<?> handler) {
        for (Method method : handler.getDeclaredMethods()) {
            if (method.getParameterCount() == 1
                    && SagaInstruction.class.isAssignableFrom(method.getParameterTypes()[0])) {
                @SuppressWarnings("unchecked")
                Class<? extends SagaInstruction> commandType =
                        (Class<? extends SagaInstruction>) method.getParameterTypes()[0];
                return stepOf(commandType);
            }
        }
        return null;
    }

    /** Reads {@code step()} off a throwaway instance - the only way a record can declare it. */
    private static IngestionStep stepOf(Class<? extends SagaInstruction> commandType) {
        try {
            var constructor = commandType.getDeclaredConstructors()[0];
            Object[] args = new Object[constructor.getParameterCount()];
            Class<?>[] types = constructor.getParameterTypes();
            for (int i = 0; i < args.length; i++) {
                args[i] = defaultFor(types[i]);
            }
            constructor.setAccessible(true);
            return ((SagaInstruction) constructor.newInstance(args)).step();
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("cannot read step() off " + commandType.getSimpleName(), e);
        }
    }

    private static Object defaultFor(Class<?> type) {
        if (type == int.class) {
            return 1;
        }
        if (type == boolean.class) {
            return false;
        }
        if (type == java.time.LocalDate.class) {
            return java.time.LocalDate.EPOCH;
        }
        return null;
    }

    private static String constant(Class<?> handler, String name) {
        try {
            Field field = handler.getDeclaredField(name);
            assertThat(Modifier.isStatic(field.getModifiers())).isTrue();
            assertThat(field.getType()).isEqualTo(String.class);
            return (String) field.get(null);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(handler.getSimpleName() + " does not declare " + name, e);
        }
    }
}
