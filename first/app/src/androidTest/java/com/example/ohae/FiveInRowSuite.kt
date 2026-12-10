package com.example.ohae

import org.junit.runner.RunWith
import org.junit.runners.Suite

@RunWith(Suite::class)
@Suite.SuiteClasses(
    ClassicRulesRegressionTest::class,
    LargeBoardEngineTest::class,
    FiveInRowStorageTest::class,
    BoardSizeMigrationTest::class,
    OnlineStorageTest::class,
    ReplayStorageTest::class,
    BoardSizesFlowTest::class,
    OnlineGameFlowTest::class
)
class FiveInRowSuite
