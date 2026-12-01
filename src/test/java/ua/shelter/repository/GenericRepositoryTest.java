package ua.shelter.repository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import ua.shelter.exception.DuplicateIdentityException;
import ua.shelter.model.Animal;
import ua.shelter.model.Keeper;
import ua.shelter.model.Species;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class GenericRepositoryTest {

    private static final Species DOG = new Species("DOG001", "Dog", "CARNIVORE");

    private GenericRepository<Animal> animals;

    @BeforeEach
    void setUp() {
        animals = new GenericRepository<>("animals", a -> a.getChipNumber());
    }

    private static Animal animal(String chip) {
        return Animal.of(chip, "Bob", DOG, LocalDate.of(2020, 1, 1), "HEALTHY");
    }

    private static Animal animal(String chip, String nickname) {
        return Animal.of(chip, nickname, DOG, LocalDate.of(2020, 1, 1), "HEALTHY");
    }

    private static <R> List<R> runConcurrently(List<Callable<R>> tasks) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(tasks.size());
        CountDownLatch ready = new CountDownLatch(tasks.size());
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<R>> futures = new ArrayList<>();
            for (Callable<R> task : tasks) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    start.await();
                    return task.call();
                }));
            }
            assertTrue(ready.await(10, TimeUnit.SECONDS));
            start.countDown();
            List<R> results = new ArrayList<>();
            for (Future<R> future : futures) {
                results.add(future.get(10, TimeUnit.SECONDS));
            }
            return results;
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    @DisplayName("add + findByIdentity finds the added item")
    void addAndFind() {
        Animal a = animal("CHIP1");
        animals.add(a);
        assertSame(a, animals.findByIdentity("CHIP1").orElseThrow());
    }

    @Test
    @DisplayName("findByIdentity on a missing identity returns an empty Optional")
    void findMissing() {
        assertTrue(animals.findByIdentity("NOPE").isEmpty());
    }

    @Test
    @DisplayName("second add with the same identity throws DuplicateIdentityException with details")
    void duplicateAddThrows() {
        animals.add(animal("CHIP1"));
        DuplicateIdentityException ex =
                assertThrows(DuplicateIdentityException.class, () -> animals.add(animal("CHIP1")));
        assertTrue(ex.getMessage().contains("CHIP1"));
        assertTrue(ex.getMessage().contains("animals"));
    }

    @Test
    @DisplayName("addIfAbsent returns false on a duplicate and keeps size unchanged")
    void addIfAbsentDuplicate() {
        assertTrue(animals.addIfAbsent(animal("CHIP1")));
        assertFalse(animals.addIfAbsent(animal("CHIP1")));
        assertEquals(1, animals.size());
    }

    @Test
    @DisplayName("removeByIdentity removes an existing item")
    void removeExisting() {
        animals.add(animal("CHIP1"));
        assertTrue(animals.removeByIdentity("CHIP1"));
        assertEquals(0, animals.size());
    }

    @Test
    @DisplayName("removeByIdentity returns false for a missing item")
    void removeMissing() {
        animals.add(animal("CHIP1"));
        assertFalse(animals.removeByIdentity("NOPE"));
        assertEquals(1, animals.size());
    }

    @Test
    @DisplayName("modifying the result of findAll does not change the repository")
    void findAllIsSafeSnapshot() {
        animals.add(animal("CHIP1"));
        List<Animal> all = animals.findAll();
        assertThrows(UnsupportedOperationException.class, all::clear);
        assertEquals(1, animals.size());
    }

    @Test
    @DisplayName("the same repository class works with a class, a mutable class and a record")
    void worksWithDifferentTypes() {
        GenericRepository<Keeper> keepers = new GenericRepository<>("keepers", k -> k.employeeBadge());
        GenericRepository<Species> species = new GenericRepository<>("species", s -> s.getSpeciesCode());

        keepers.add(new Keeper("K1", "Ivan Petrenko", LocalDate.of(2015, 1, 1)));
        species.add(DOG);
        animals.add(animal("CHIP1"));

        assertTrue(keepers.findByIdentity("K1").isPresent());
        assertTrue(species.findByIdentity("DOG001").isPresent());
        assertTrue(animals.findByIdentity("CHIP1").isPresent());
    }

    @Test
    @DisplayName("add(null) and a blank identity throw IllegalArgumentException")
    void rejectsNullAndBlankIdentity() {
        assertThrows(IllegalArgumentException.class, () -> animals.add(null));

        GenericRepository<String> strings = new GenericRepository<>("strings", s -> s);
        assertThrows(IllegalArgumentException.class, () -> strings.add("   "));
        assertEquals(0, strings.size());
    }

    @Test
    @DisplayName("addAll accepts a collection of a subtype thanks to the wildcard")
    void addAllAcceptsSubtypes() {
        GenericRepository<Number> numbers = new GenericRepository<>("numbers", n -> n.toString());
        List<Integer> ints = List.of(1, 2, 3);
        numbers.addAll(ints);
        assertEquals(3, numbers.size());
    }

    @Test
    @DisplayName("replace swaps the item with the same identity and returns true")
    void replaceExistingItem() {
        animals.add(animal("CHIP1", "Bob"));
        Animal updated = animal("CHIP1", "Rex");

        assertTrue(animals.replace(updated));

        assertSame(updated, animals.findByIdentity("CHIP1").orElseThrow());
        assertEquals("Rex", animals.findByIdentity("CHIP1").orElseThrow().getNickname());
        assertEquals(1, animals.size());
    }

    @Test
    @DisplayName("replace keeps the position of the item in the repository")
    void replaceKeepsInsertionOrder() {
        animals.add(animal("CHIP1", "Bob"));
        animals.add(animal("CHIP2", "Rex"));
        animals.add(animal("CHIP3", "Max"));

        animals.replace(animal("CHIP2", "Luna"));

        List<String> chips = animals.findAll().stream().map(Animal::getChipNumber).toList();
        assertEquals(List.of("CHIP1", "CHIP2", "CHIP3"), chips);
    }

    @Test
    @DisplayName("replace of a missing item adds nothing and returns false")
    void replaceMissingItem() {
        animals.add(animal("CHIP1"));

        assertFalse(animals.replace(animal("CHIP2")));

        assertEquals(1, animals.size());
        assertTrue(animals.findByIdentity("CHIP2").isEmpty());
    }

    @Test
    @DisplayName("replace(null) throws IllegalArgumentException")
    void replaceRejectsNull() {
        assertThrows(IllegalArgumentException.class, () -> animals.replace(null));
    }

    @Test
    @DisplayName("identityOf returns the identity produced by the extractor")
    void identityOfReturnsIdentity() {
        assertEquals("CHIP1", animals.identityOf(animal("chip1")));
    }

    @Test
    @DisplayName("identityOf rejects null and a blank identity")
    void identityOfRejectsNullAndBlank() {
        GenericRepository<String> strings = new GenericRepository<>("strings", s -> s);

        assertThrows(IllegalArgumentException.class, () -> animals.identityOf(null));
        assertThrows(IllegalArgumentException.class, () -> strings.identityOf("   "));
    }

    @Test
    @DisplayName("concurrent add of the same identity succeeds exactly once, the rest are duplicates")
    void concurrentAddOfSameIdentity() throws Exception {
        int threads = 16;
        Callable<Boolean> task = () -> {
            try {
                animals.add(animal("CHIP1"));
                return true;
            } catch (DuplicateIdentityException e) {
                return false;
            }
        };

        List<Boolean> results = runConcurrently(Collections.nCopies(threads, task));

        assertEquals(1, results.stream().filter(Boolean::booleanValue).count());
        assertEquals(threads - 1, results.stream().filter(result -> !result).count());
        assertEquals(1, animals.size());
    }

    @Test
    @DisplayName("concurrent addIfAbsent of the same identity returns true exactly once")
    void concurrentAddIfAbsentOfSameIdentity() throws Exception {
        int threads = 16;
        Callable<Boolean> task = () -> animals.addIfAbsent(animal("CHIP1"));

        List<Boolean> results = runConcurrently(Collections.nCopies(threads, task));

        assertEquals(1, results.stream().filter(Boolean::booleanValue).count());
        assertEquals(1, animals.size());
    }

    @Test
    @DisplayName("concurrent add, replace and remove of different identities keep the repository consistent")
    void concurrentMixedOperations() throws Exception {
        int count = 100;
        for (int i = 0; i < count; i++) {
            animals.add(animal("CHIP" + i, "Old"));
        }

        List<Callable<Boolean>> tasks = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            String chip = "CHIP" + i;
            if (i % 2 == 0) {
                tasks.add(() -> animals.removeByIdentity(chip));
            } else {
                tasks.add(() -> animals.replace(animal(chip, "New")));
            }
        }
        for (int i = count; i < count * 2; i++) {
            String chip = "CHIP" + i;
            tasks.add(() -> animals.addIfAbsent(animal(chip, "Fresh")));
        }

        List<Boolean> results = runConcurrently(tasks);

        assertTrue(results.stream().allMatch(Boolean::booleanValue));
        assertEquals(count / 2 + count, animals.size());
        for (int i = 1; i < count; i += 2) {
            assertEquals("New", animals.findByIdentity("CHIP" + i).orElseThrow().getNickname());
        }
        for (int i = 0; i < count; i += 2) {
            assertTrue(animals.findByIdentity("CHIP" + i).isEmpty());
        }
    }
}