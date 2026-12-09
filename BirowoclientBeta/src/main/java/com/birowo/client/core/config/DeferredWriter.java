package com.birowo.client.core.config;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Writes something to disk without holding the game up while it does so.
 *
 * <p>Writing a file takes a moment, and a moment on the thread of the game is a moment in which
 * the game does not draw. A file that is written every time a feature is switched on and off is
 * therefore written by a thread of its own, and the game carries on while it is written.
 *
 * <p>Only one write is ever in flight: a request that arrives while a write is running is kept
 * for afterwards, so that the file is never written by two threads at once and the last change
 * is never lost.
 */
public final class DeferredWriter {
	/**
	 * The work that is to be done, run on the thread of the writer.
	 */
	private final Runnable action;

	/**
	 * The thread the work is done on.
	 */
	private final ExecutorService worker;

	/**
	 * Whether a piece of work is waiting to be done.
	 */
	private final AtomicBoolean queued = new AtomicBoolean();

	/**
	 * Whether the work has to be done again, because something changed while it was being done.
	 */
	private final AtomicBoolean dirty = new AtomicBoolean();

	/**
	 * @param action the work that is to be done
	 */
	public DeferredWriter(Runnable action) {
		this.action = action;
		this.worker = Executors.newSingleThreadExecutor(task -> {
			Thread thread = new Thread(task, "BirowoClient/Writer");
			thread.setDaemon(true);

			return thread;
		});
	}

	/**
	 * Asks for the work to be done, without waiting for it.
	 */
	public void request() {
		dirty.set(true);

		if (!queued.compareAndSet(false, true)) {
			// The work is already waiting to be done, and it will pick up the change.
			return;
		}

		worker.execute(() -> {
			try {
				while (dirty.getAndSet(false)) {
					action.run();
				}
			} catch (RuntimeException e) {
				// A file that cannot be written must not take the game down with it.
			} finally {
				queued.set(false);

				// A change that arrived in the last moment is not lost.
				if (dirty.get()) {
					request();
				}
			}
		});
	}

	/**
	 * Waits for the work that is in flight to be done.
	 *
	 * <p>This is used when the game is closing: the file has to be written before the game is
	 * gone, and there is no time to wait for it afterwards.
	 */
	public void flush() {
		while (queued.get() || dirty.get()) {
			try {
				Thread.sleep(1L);
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
				return;
			}
		}
	}

	/**
	 * Stops the writer. The work that is in flight is finished first.
	 */
	public void close() {
		flush();
		worker.shutdown();

		try {
			worker.awaitTermination(5L, TimeUnit.SECONDS);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}
}
