/*
 * Licensed to the Apache Software Foundation (ASF) under one
 * or more contributor license agreements.  See the NOTICE file
 * distributed with this work for additional information
 * regarding copyright ownership.  The ASF licenses this file
 * to you under the Apache License, Version 2.0 (the
 * "License"); you may not use this file except in compliance
 * with the License.  You may obtain a copy of the License at
 *
 *   http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied.  See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */
package org.netbeans.modules.nbfx.ide.vcs;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.Before;
import org.junit.Test;
import org.netbeans.modules.nbfx.test.fx.JavaFxTestSupport;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/** The reads of a repository that the Git menus and the Git tool bar share. */
public class GitRepositoryReadsTest {

    /** What is read is told on the FX thread: there has to be one. */
    @Before
    public void toolkit() throws Exception {
        JavaFxTestSupport.onFx(() -> { });
    }

    @Test
    public void whoAsksForARepositoryThatWaitsToBeReadSharesThatReadAndTwoAreReadSideBySide() throws Exception {
        Path first = Path.of("/repos/first");
        Path second = Path.of("/repos/second");
        Path third = Path.of("/repos/third");
        List<Path> read = new CopyOnWriteArrayList<>();
        CountDownLatch bothStarted = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);
        GitRepositoryReads reads = new GitRepositoryReads(root -> {
            read.add(root);
            if (!root.equals(third)) {
                bothStarted.countDown();
                await(go);
            }
            return GitToolBarTest.info(root, "main", null, false);
        });
        List<String> told = new CopyOnWriteArrayList<>();
        CountDownLatch all = new CountDownLatch(5);

        reads.read(first, info -> tell(told, all, "first"), failure -> { });
        reads.read(second, info -> tell(told, all, "second"), failure -> { });
        // Two repositories are read at a time, each as long as it takes: not one after the other.
        assertTrue("both are being read", bothStarted.await(5, TimeUnit.SECONDS));

        // A third waits for one of them, and all that ask for it meanwhile wait for its one read.
        reads.read(third, info -> tell(told, all, "third a"), failure -> { });
        reads.read(third, info -> tell(told, all, "third b"), failure -> { });
        reads.read(third, info -> tell(told, all, "third c"), failure -> { });
        assertNull("not read yet", reads.last(third));
        go.countDown();

        assertTrue(told.toString(), all.await(5, TimeUnit.SECONDS));
        assertEquals("the third is read once", 3, read.size());
        assertEquals(1, read.stream().filter(third::equals).count());
        assertTrue(told.toString(), told.containsAll(List.of("third a", "third b", "third c")));
        assertEquals(third, reads.last(third).root());

        // Asked once it was read, it is read again: what is asked for may be what changed.
        CountDownLatch again = new CountDownLatch(1);
        reads.read(third, info -> again.countDown(), failure -> { });
        assertTrue(again.await(5, TimeUnit.SECONDS));
        assertEquals(2, read.stream().filter(third::equals).count());
    }

    @Test
    public void oneToldOfAReadThatFailsKeepsNoneOfTheOthersFromBeingTold() throws Exception {
        Path first = Path.of("/repos/first");
        Path second = Path.of("/repos/second");
        Path third = Path.of("/repos/third");
        CountDownLatch bothStarted = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);
        GitRepositoryReads reads = new GitRepositoryReads(root -> {
            if (!root.equals(third)) {
                bothStarted.countDown();
                await(go);
            }
            return GitToolBarTest.info(root, "main", null, false);
        });
        reads.read(first, info -> { }, failure -> { });
        reads.read(second, info -> { }, failure -> { });
        assertTrue(bothStarted.await(5, TimeUnit.SECONDS));
        // Three wait for the one read of the third: the one in the middle fails.
        List<String> told = new CopyOnWriteArrayList<>();
        CountDownLatch others = new CountDownLatch(2);
        reads.read(third, info -> tell(told, others, "before"), failure -> { });
        reads.read(third, info -> {
            throw new IllegalStateException("of the one told");
        }, failure -> { });
        reads.read(third, info -> tell(told, others, "after"), failure -> { });
        go.countDown();
        assertTrue(told.toString(), others.await(5, TimeUnit.SECONDS));
        assertEquals(List.of("before", "after"), told);
    }

    @Test
    public void whatIsReadIsToldOnTheFxThreadAndWhatCannotBeReadIsSaidAndNoLongerKnown() throws Exception {
        Path root = Path.of("/repos/one");
        boolean[] fails = {false};
        GitRepositoryReads reads = new GitRepositoryReads(asked -> {
            if (fails[0]) {
                throw new IOException("not a git repository");
            }
            return GitToolBarTest.info(asked, "main", null, false);
        });
        GitRepositoryInfo[] read = new GitRepositoryInfo[1];
        boolean[] onFx = new boolean[2];
        CountDownLatch done = new CountDownLatch(1);
        reads.read(root, info -> {
            read[0] = info;
            onFx[0] = javafx.application.Platform.isFxApplicationThread();
            done.countDown();
        }, failure -> done.countDown());
        assertTrue(done.await(5, TimeUnit.SECONDS));
        assertTrue(onFx[0]);
        assertSame("kept until it is read again", read[0], reads.last(root));
        assertNull(reads.last(null));

        fails[0] = true;
        Exception[] said = new Exception[1];
        CountDownLatch failed = new CountDownLatch(1);
        reads.read(root, info -> failed.countDown(), failure -> {
            said[0] = failure;
            onFx[1] = javafx.application.Platform.isFxApplicationThread();
            failed.countDown();
        });
        assertTrue(failed.await(5, TimeUnit.SECONDS));
        assertEquals("not a git repository", said[0].getMessage());
        assertTrue(onFx[1]);
        assertNull("nothing is known of it any more", reads.last(root));
        JavaFxTestSupport.onFx(() -> { });
    }

    @Test
    public void aReadThatEndsAfterANewerOneDoesNotCountAndWhoAskedForItIsToldTheNewer() throws Exception {
        Path root = Path.of("/repos/one");
        CountDownLatch olderStarted = new CountDownLatch(1);
        CountDownLatch olderEnds = new CountDownLatch(1);
        java.util.concurrent.atomic.AtomicInteger count = new java.util.concurrent.atomic.AtomicInteger();
        GitRepositoryReads reads = new GitRepositoryReads(asked -> {
            if (count.incrementAndGet() % 2 == 1) {
                olderStarted.countDown();
                await(olderEnds);
                return GitToolBarTest.info(asked, "older", null, false);
            }
            return GitToolBarTest.info(asked, "newer", null, false);
        });
        List<String> told = new CopyOnWriteArrayList<>();
        CountDownLatch newer = new CountDownLatch(1);
        CountDownLatch older = new CountDownLatch(1);

        reads.read(root, info -> tell(told, older, "first: " + info.head()), failure -> { });
        assertTrue(olderStarted.await(5, TimeUnit.SECONDS));
        // It is being read: what changed meanwhile is read by one more, which ends first.
        reads.read(root, info -> tell(told, newer, "second: " + info.head()), failure -> { });
        assertTrue(newer.await(5, TimeUnit.SECONDS));
        olderEnds.countDown();
        assertTrue(older.await(5, TimeUnit.SECONDS));

        assertEquals(List.of("second: newer", "first: newer"), told);
        assertEquals("newer", reads.last(root).head());

        // So with a newer one that found no repository: what the older had is not known to hold.
        told.clear();
        CountDownLatch startedAgain = new CountDownLatch(1);
        CountDownLatch endsAgain = new CountDownLatch(1);
        java.util.concurrent.atomic.AtomicInteger again = new java.util.concurrent.atomic.AtomicInteger();
        GitRepositoryReads failing = new GitRepositoryReads(asked -> {
            if (again.incrementAndGet() == 1) {
                startedAgain.countDown();
                await(endsAgain);
                return GitToolBarTest.info(asked, "older", null, false);
            }
            throw new IOException("no repository any more");
        });
        CountDownLatch both = new CountDownLatch(2);
        failing.read(root, info -> tell(told, both, "first: " + info.head()), failure -> tell(told, both, "first failed"));
        assertTrue(startedAgain.await(5, TimeUnit.SECONDS));
        failing.read(root, info -> tell(told, both, "second: " + info.head()), failure -> {
            tell(told, both, "second failed");
            endsAgain.countDown();
        });
        assertTrue(both.await(5, TimeUnit.SECONDS));
        assertEquals(List.of("second failed", "first failed"), told);
        assertNull(failing.last(root));
    }

    private static void tell(List<String> told, CountDownLatch all, String who) {
        told.add(who);
        all.countDown();
    }

    private static void await(CountDownLatch latch) throws IOException {
        try {
            if (!latch.await(5, TimeUnit.SECONDS)) {
                throw new IOException("never let go");
            }
        } catch (InterruptedException ex) {
            throw new IOException(ex);
        }
    }
}
