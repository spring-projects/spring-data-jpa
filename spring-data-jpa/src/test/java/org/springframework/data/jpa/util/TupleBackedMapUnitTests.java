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
import static org.mockito.Mockito.*;

import jakarta.persistence.Tuple;
import jakarta.persistence.TupleElement;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.metamodel.EntityType;
import jakarta.persistence.metamodel.SingularAttribute;

import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;

/**
 * Unit tests for {@link TupleBackedMap}.
 *
 * @author JungKyun Ryu
 * @author Christoph Strobl
 */
class TupleBackedMapUnitTests {

	@ParameterizedTest // GH-4450
	@NullSource
	@MethodSource("nonStringKeys")
	void containsKeyReturnsFalseForNonStringKey(@Nullable Object key) {

		TupleBackedMap map = new TupleBackedMap(mock(Tuple.class));

		assertThat(map.containsKey(key)).isFalse();
		assertThat(map.get(key)).isNull();
	}

	@Test // GH-4450
	void doesNotExposeUnaliasedNonPathElements() {

		TupleBackedMap map = new TupleBackedMap(tuple(new Object[] { "Dave", 1L, "dave@dmband.com" }, null, null, "mail"));

		assertThat(map.size()).isOne();
		assertThat(map.isEmpty()).isFalse();
		assertThat(map.keySet()).containsExactly("mail");
		assertThat(map.values()).containsExactly("dave@dmband.com");
		assertThat(map.entrySet()).containsExactly(Map.entry("mail", "dave@dmband.com"));
		assertThat(map.containsValue("dave@dmband.com")).isTrue();
		assertThat(map.containsValue("Dave")).isFalse();
	}

	@Test // GH-4450
	void isEmptyWhenNoElementIsAliased() {

		TupleBackedMap map = new TupleBackedMap(tuple(new Object[] { "Dave" }, (String) null));

		assertThat(map.isEmpty()).isTrue();
		assertThat(map.size()).isZero();
		assertThat(map.keySet()).isEmpty();
		assertThat(map.values()).isEmpty();
		assertThat(map.entrySet()).isEmpty();
	}

	@Test // GH-4450
	void exposesUnaliasedPathsByPropertyPath() {

		Path<?> root = root();
		Path<?> manager = path(root, "manager");

		TupleBackedMap map = new TupleBackedMap(tuple(new Object[] { "Dave", "Oliver", "dave@dmband.com" },
				path(root, "firstname"), path(manager, "firstname"), aliased("mail")));

		assertThat(map.keySet()).containsExactly("mail", "firstname", "manager.firstname");
		assertThat(map.get("firstname")).isEqualTo("Dave");
		assertThat(map.get("manager.firstname")).isEqualTo("Oliver");
		assertThat(map.containsKey("manager.firstname")).isTrue();
		assertThat(map.entrySet()).containsExactly(Map.entry("mail", "dave@dmband.com"), Map.entry("firstname", "Dave"),
				Map.entry("manager.firstname", "Oliver"));
	}

	@Test // GH-4450
	void explicitAliasWinsOverPropertyPath() {

		Path<?> root = root();

		TupleBackedMap map = new TupleBackedMap(
				tuple(new Object[] { "Dave", "Matthews" }, path(root, "firstname"), aliased("firstname")));

		assertThat(map.size()).isOne();
		assertThat(map.get("firstname")).isEqualTo("Matthews");
	}

	@Test // GH-4450
	void firstPropertyPathWinsOnCollision() {

		Path<?> root = root();

		TupleBackedMap map = new TupleBackedMap(
				tuple(new Object[] { "Dave", "Oliver" }, path(root, "firstname"), path(root, "firstname")));

		assertThat(map.size()).isOne();
		assertThat(map.get("firstname")).isEqualTo("Dave");
	}

	@Test // GH-4450
	void doesNotExposeUnaliasedRootPath() {

		TupleBackedMap map = new TupleBackedMap(tuple(new Object[] { new Object() }, root()));

		assertThat(map).isEmpty();
	}

	@Test // GH-4450
	void doesNotExposePathWithNonAttributeSegment() {

		Path<?> treated = mock(Path.class);
		doReturn(mock(EntityType.class)).when(treated).getModel();
		doReturn(root()).when(treated).getParentPath();

		TupleBackedMap map = new TupleBackedMap(tuple(new Object[] { "Dave" }, path(treated, "firstname")));

		assertThat(map).isEmpty();
	}

	@Test // GH-4450
	void underscoreAwareResolvesCamelCaseNameBeforeAndAfterEnumeration() {

		TupleBackedMap map = new TupleBackedMap(
				TupleBackedMap.underscoreAware(tuple(new Object[] { "secondary@dmband.com" }, "secondary_email_address")));

		assertThat(map.get("secondaryEmailAddress")).isEqualTo("secondary@dmband.com");
		assertThat(map.containsKey("secondaryEmailAddress")).isTrue();

		assertThat(map.entrySet()).containsExactly(Map.entry("secondary_email_address", "secondary@dmband.com"));

		assertThat(map.get("secondaryEmailAddress")).isEqualTo("secondary@dmband.com");
		assertThat(map.containsKey("secondaryEmailAddress")).isTrue();
		assertThat(map.containsKey("primaryEmailAddress")).isFalse();
		assertThat(map.get("primaryEmailAddress")).isNull();
	}

	static Stream<Arguments> nonStringKeys() {
		return Stream.of(Arguments.of(1), Arguments.of(new Object()), Arguments.of(new StringBuilder("key")));
	}

	private static Tuple tuple(Object[] values, @Nullable String... aliases) {
		return tuple(values, Stream.of(aliases).map(TupleBackedMapUnitTests::aliased).toArray(TupleElement<?>[]::new));
	}

	private static Tuple tuple(Object[] values, TupleElement<?>... elements) {

		Tuple tuple = mock(Tuple.class);

		when(tuple.getElements()).thenReturn(List.of(elements));
		doThrow(IllegalArgumentException.class).when(tuple).get(anyString());
		doReturn(values).when(tuple).toArray();

		for (int i = 0; i < values.length; i++) {

			doReturn(values[i]).when(tuple).get(i);

			String alias = elements[i].getAlias();
			if (alias != null) {
				doReturn(values[i]).when(tuple).get(alias);
			}
		}

		return tuple;
	}

	private static TupleElement<?> aliased(@Nullable String alias) {

		TupleElement<?> element = mock(TupleElement.class);
		when(element.getAlias()).thenReturn(alias);
		return element;
	}

	private static Root<?> root() {

		Root<?> root = mock(Root.class);
		doThrow(UnsupportedOperationException.class).when(root).getModel();
		return root;
	}

	private static Path<?> path(Path<?> parent, String name) {

		SingularAttribute<?, ?> attribute = mock(SingularAttribute.class);
		when(attribute.getName()).thenReturn(name);

		Path<?> path = mock(Path.class);
		doReturn(attribute).when(path).getModel();
		doReturn(parent).when(path).getParentPath();
		return path;
	}
}
