/*
 * Copyright © 2021-present Arcade Data Ltd (info@arcadedata.com)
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
 *
 * SPDX-FileCopyrightText: 2021-present Arcade Data Ltd (info@arcadedata.com)
 * SPDX-License-Identifier: Apache-2.0
 */
package com.arcadedb.bolt;

import org.neo4j.driver.AuthTokens;
import org.neo4j.driver.Config;
import org.neo4j.driver.Driver;
import org.neo4j.driver.GraphDatabase;
import org.neo4j.driver.Session;
import org.neo4j.driver.SessionConfig;
import org.neo4j.driver.summary.Plan;
import org.neo4j.driver.summary.ResultSummary;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The plan of an EXPLAIN names what the statement returns, the way Neo4j's does.
 * <p>
 * Neo4j's root operator is the ProduceResults one and its "Details" argument is the comma-separated list of the
 * identifiers the statement returns. A client that explains a statement to learn what it returns reads that argument:
 * the neo4j-migrations tool reads it to find the identifier a refactoring query returns, and every refactoring that
 * needs one fails without it.
 */
class BoltExplainPlanDetailsTest extends BaseBoltServerTest {

  private Driver getDriver() {
    return GraphDatabase.driver(
        getServerBoltUrl(),
        AuthTokens.basic("root", DEFAULT_PASSWORD_FOR_TESTS),
        Config.builder()
            .withoutEncryption()
            .build()
    );
  }

  @Test
  void thePlanNamesWhatTheStatementReturns() {
    try (Driver driver = getDriver()) {
      try (Session session = driver.session(SessionConfig.forDatabase(getDatabaseName()))) {
        final ResultSummary summary = session.run("EXPLAIN MATCH (n:ExplainDetails) RETURN n").consume();

        assertThat(summary.hasPlan()).isTrue();
        final Plan plan = summary.plan();
        assertThat(plan).isNotNull();

        // The "Details" argument names the identifiers the statement returns
        assertThat(plan.arguments()).containsKey("Details");
        assertThat(plan.arguments().get("Details").asString()).isEqualTo("n");

        // and the plan is a tree, so it has the child that produced them
        assertThat(plan.children()).hasSize(1);
        assertThat(plan.children().getFirst().identifiers()).contains("n");
      }
    }
  }

  @Test
  void thePlanNamesEveryReturnedIdentifier() {
    try (Driver driver = getDriver()) {
      try (Session session = driver.session(SessionConfig.forDatabase(getDatabaseName()))) {
        final ResultSummary summary = session.run("EXPLAIN MATCH (n:ExplainDetails) RETURN n.name AS name, n.age AS age")
            .consume();

        final Plan plan = summary.plan();
        assertThat(plan).isNotNull();
        assertThat(plan.arguments()).containsKey("Details");
        assertThat(plan.arguments().get("Details").asString()).isEqualTo("name, age");
        assertThat(plan.children()).hasSize(1);
      }
    }
  }

  @Test
  void thePlanOfAStatementWithNoColumnsCarriesNoDetails() {
    try (Driver driver = getDriver()) {
      try (Session session = driver.session(SessionConfig.forDatabase(getDatabaseName()))) {
        // A statement that returns nothing has no identifier to name, so the plan carries no Details rather than an
        // empty one: a client that reads the argument finds it absent, as it finds it absent in Neo4j for a plan
        // that names nothing.
        final ResultSummary summary = session.run("EXPLAIN MATCH (n:ExplainDetails) WHERE false RETURN n").consume();

        final Plan plan = summary.plan();
        assertThat(plan).isNotNull();
        assertThat(plan.arguments()).doesNotContainKey("Details");
      }
    }
  }
}
