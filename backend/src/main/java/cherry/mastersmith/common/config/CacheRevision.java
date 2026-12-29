/*
 * Copyright 2026 agwlvssainokuni
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package cherry.mastersmith.common.config;

import java.util.concurrent.atomic.AtomicLong;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * キャッシュの版（PRM-013）。キャッシュの鍵に含め、進めることで全部を捨てたことにする。
 *
 * <p>「捨てる」方式では、変更の前の値を読んでいた別の要求が、捨てた後に古い値を入れ直すことがある。版を鍵に含めれば、
 * 古い値は古い版の鍵に入り、二度と読まれない。
 */
@Component("cacheRevision")
public class CacheRevision {

    private final AtomicLong revision = new AtomicLong();

    public long current() {
        return revision.get();
    }

    /** 今のトランザクションが確定したら、版を進める。 */
    public void advanceAfterCommit() {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            revision.incrementAndGet();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                revision.incrementAndGet();
            }
        });
    }
}
