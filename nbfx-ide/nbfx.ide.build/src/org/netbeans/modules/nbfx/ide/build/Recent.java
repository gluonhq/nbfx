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
package org.netbeans.modules.nbfx.ide.build;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;
import java.util.function.LongSupplier;

/**
 * What was found out a moment ago, kept for a moment: the answers to a question that is asked
 * again and again in a burst - whether a path the output of a build names is a file, which the
 * frames of a stack trace and the warnings of one file ask line after line - and that costs a
 * look at the disk each time. An answer is good for a short while only, as the build that
 * writes the output writes files too; and only so many are kept, the ones asked for last.
 * Safe to use from any thread.
 *
 * @param <K> what is asked about
 * @param <V> the answer
 */
final class Recent<K, V> {

    private final int most;
    private final long nanos;
    private final LongSupplier clock;
    private final Map<K, Answer<V>> answers;

    private record Answer<V>(V value, long at) {
    }

    /**
     * @param most   the most answers kept
     * @param millis how long an answer is good for
     */
    Recent(int most, long millis) {
        this(most, millis, System::nanoTime);
    }

    /** With {@code clock} for the time, in nanoseconds: for tests. */
    Recent(int most, long millis, LongSupplier clock) {
        this.most = most;
        this.nanos = millis * 1_000_000;
        this.clock = clock;
        this.answers = new LinkedHashMap<>(16, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<K, Answer<V>> eldest) {
                return size() > Recent.this.most;
            }
        };
    }

    /**
     * The answer for {@code key}: the one {@code find} gave a moment ago, or else what it gives
     * now. {@code find} is called outside the lock: two threads asking at once may both ask it.
     * An answer may be {@code null}, and is kept as any other.
     */
    V get(K key, Function<K, V> find) {
        long now = clock.getAsLong();
        synchronized (answers) {
            Answer<V> known = answers.get(key);
            if (known != null && now - known.at() < nanos) {
                return known.value();
            }
        }
        V value = find.apply(key);
        synchronized (answers) {
            answers.put(key, new Answer<>(value, now));
        }
        return value;
    }

    /** Forgets every answer. */
    void clear() {
        synchronized (answers) {
            answers.clear();
        }
    }
}
