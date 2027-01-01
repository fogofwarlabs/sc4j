package demo;

import java.util.Timer;
import java.util.TimerTask;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.LongAdder;
import java.util.stream.IntStream;

/**
 * Uses threads, executors, timers, futures and parallel streams.
 */
final class Threads {
    static String run() throws InterruptedException, ExecutionException {
        AtomicInteger number = new AtomicInteger();
        LongAdder adder = new LongAdder();
        ConcurrentHashMap<String, Integer> map = new ConcurrentHashMap<>();

        try (ExecutorService pool = Executors.newFixedThreadPool(2); ExecutorService virtual = Executors.newVirtualThreadPerTaskExecutor()) {
            pool.submit(number::incrementAndGet).get();
            virtual.submit(() -> map.merge("a", 1, Integer::sum)).get();
        }

        Thread thread = new Thread(adder::increment, "worker");

        thread.setDaemon(true);
        thread.start();
        thread.join();

        Timer timer = new Timer(true);

        timer.schedule(new TimerTask() {
            @Override
            public void run() {
                number.get();
            }
        }, 1);
        timer.cancel();

        int future = CompletableFuture.supplyAsync(() -> 5).thenCombine(CompletableFuture.completedFuture(6), Integer::sum).get();

        return number + " " + adder + " " + map + " " + future + " " + IntStream.range(0, 100).parallel().sum();
    }

    private Threads() {
    }
}
