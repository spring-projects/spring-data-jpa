/*
 * Copyright 2026-present the original author or authors.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.springframework.data.jpa.util;

import static org.assertj.core.api.Assertions.*;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.Tuple;

import java.util.Map;

import org.assertj.core.api.SoftAssertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.springframework.data.jpa.domain.sample.User;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.transaction.annotation.Transactional;

/**
 * Integration tests for {@link TupleBackedMap}.
 *
 * @author Christoph Strobl
 */
@Transactional
@ExtendWith(SpringExtension.class)
@ContextConfiguration("classpath:hibernate-infrastructure.xml")
class TupleBackedMapIntegrationTests {

	@PersistenceContext EntityManager em;

	@Test // GH-4450
	void exposesUnaliasedPathsByPropertyPath() {

		User manager = new User("Oliver", "Gierke", "ogierke@gopivotal.com");
		User user = new User("Dave", "Matthews", "dave@dmband.com");
		user.setManager(manager);
		em.persist(manager);
		em.persist(user);
		em.flush();

		Tuple tuple = em.createQuery(
				"select u.firstname, count(u) as cnt, m.firstname, u.address.city, u from User u join u.manager m group by u, m.firstname",
				Tuple.class).getSingleResult();

		TupleBackedMap map = new TupleBackedMap(tuple);

		SoftAssertions softly = new SoftAssertions();

		softly.assertThat(map.keySet()).containsExactly("cnt", "firstname", "manager.firstname", "address.city");
		softly.assertThat(map.get("firstname")).isEqualTo("Dave");
		softly.assertThat(map.get("manager.firstname")).isEqualTo("Oliver");
		softly.assertThat(map.containsKey("address.city")).isTrue();
		softly.assertThat(map.get("cnt")).isEqualTo(1L);
		softly.assertThat(map.size()).isEqualTo(4);
		softly.assertThat(map.values()).containsExactly(1L, "Dave", "Oliver", null);
		softly.assertThat(map.containsValue(user)).isFalse();

		softly.assertThat(map.containsKey(null)).isFalse();
		softly.assertThat(map.get(null)).isNull();

		softly.assertAll();
	}

	@Test // GH-4450
	void explicitAliasWinsOverPropertyPath() {

		em.persist(new User("Dave", "Matthews", "dave@dmband.com"));
		em.flush();

		Tuple tuple = em.createQuery("select u.firstname, u.lastname as firstname from User u", Tuple.class)
				.getSingleResult();

		TupleBackedMap map = new TupleBackedMap(tuple);

		assertThat(map.entrySet()).containsExactly(Map.entry("firstname", "Matthews"));
	}

	@Test // GH-4450
	void resolvableAliasWinsOverPropertyPathForReusedPath() {

		User user = new User("Dave", null, "dave@dmband.com");
		em.persist(user);
		em.flush();

		Tuple tuple = em
				.createQuery("select u.firstname, u.lastname as firstname, u.lastname as lastName from User u", Tuple.class)
				.getSingleResult();

		TupleBackedMap map = new TupleBackedMap(tuple);

		assertThat(map.containsKey("firstname")).isTrue();
		assertThat(map.get("firstname")).isNull();
		assertThat(map.get("lastName")).isNull();
	}

	@Test // GH-4450
	void toleratesDerivedRoot() {

		em.persist(new User("Dave", "Matthews", "dave@dmband.com"));
		em.flush();

		Tuple tuple = em
				.createQuery("select d.entity.firstname, 1 as one from (select u as entity from User u) d", Tuple.class)
				.getSingleResult();

		TupleBackedMap map = new TupleBackedMap(tuple);
		assertThat(map.entrySet()).containsExactly(Map.entry("one", 1), Map.entry("entity.firstname", "Dave"));
	}

	@Test // GH-4450
	void preservesDistinctNativeColumnsWithCaseSensitiveAliases() {

		em.persist(new User("Dave", "Matthews", "dave@dmband.com"));
		em.flush();

		Tuple tuple = (Tuple) em.createNativeQuery("select 1 as \"x\", 2 as \"X\" from SD_User", Tuple.class)
				.getSingleResult();

		TupleBackedMap map = new TupleBackedMap(tuple);

		assertThat(map.keySet()).containsExactly("x", "X");
		assertThat(map.values()).containsExactly(1, 2);
		assertThat(map.entrySet()).containsExactly(Map.entry("x", 1), Map.entry("X", 2));
		assertThat(map.get("x")).isEqualTo(1);
		assertThat(map.get("X")).isEqualTo(2);
		assertThat(map.containsValue(1)).isTrue();
	}

	@Test // GH-4450
	void resolvesNativeColumnsWithDuplicateLabels() {

		em.persist(new User("Dave", "Matthews", "dave@dmband.com"));
		em.flush();

		Tuple tuple = (Tuple) em.createNativeQuery("select 1 as x, 2 as x, 3 as y from SD_User", Tuple.class)
				.getSingleResult();

		TupleBackedMap map = new TupleBackedMap(tuple);

		assertThat(map.get("y")).isEqualTo(3);
		assertThat(map.keySet()).containsExactlyInAnyOrder("X", "Y");
	}
}
