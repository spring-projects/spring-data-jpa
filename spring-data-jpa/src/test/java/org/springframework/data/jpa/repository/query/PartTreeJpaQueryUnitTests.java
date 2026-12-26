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
package org.springframework.data.jpa.repository.query;

import static org.assertj.core.api.Assertions.*;

import java.lang.reflect.Method;
import java.time.LocalDate;
import java.util.Collection;
import java.util.Currency;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.ParametersSource;
import org.springframework.data.repository.query.parser.PartTree;
import org.springframework.util.ReflectionUtils;

/**
 * Unit tests for the parameter type validation in {@link PartTreeJpaQuery}.
 *
 * @author Daksh Khungla
 */
class PartTreeJpaQueryUnitTests {

	@Test
	void rejectsParameterTypeThatCannotBeBoundToTheProperty() {

		assertThatExceptionOfType(IllegalStateException.class) //
				.isThrownBy(() -> validate("findByFirstname", Float.class)) //
				.withMessageContaining("firstname") //
				.withMessageContaining("String") //
				.withMessageContaining("Float");
	}

	@Test
	void rejectsParameterTypeForANegatedProperty() {

		assertThatExceptionOfType(IllegalStateException.class) //
				.isThrownBy(() -> validate("findByFirstnameNot", Float.class)) //
				.withMessageContaining("firstname") //
				.withMessageContaining("String") //
				.withMessageContaining("Float");
	}

	@Test
	void acceptsParameterOfThePropertyType() {
		assertThatCode(() -> validate("findByFirstname", String.class)).doesNotThrowAnyException();
	}

	@Test
	void acceptsNumberParameterForANumberProperty() {
		assertThatCode(() -> validate("findByAge", Long.class)).doesNotThrowAnyException();
	}

	@Test
	void acceptsStringParameterForANumberProperty() {
		assertThatCode(() -> validate("findByAge", String.class)).doesNotThrowAnyException();
	}

	@Test
	void acceptsStringParameterForADateProperty() {
		assertThatCode(() -> validate("findByBirthday", String.class)).doesNotThrowAnyException();
	}

	@Test
	void acceptsEnumParameterForAStringProperty() {
		assertThatCode(() -> validate("findByStatus", Status.class)).doesNotThrowAnyException();
	}

	@Test
	void acceptsStringParameterForAUuidProperty() {
		assertThatCode(() -> validate("findByReference", String.class)).doesNotThrowAnyException();
	}

	@Test
	void acceptsStringParameterForAPropertyWithAConverter() {
		assertThatCode(() -> validate("findByCurrency", String.class)).doesNotThrowAnyException();
	}

	@Test
	void acceptsStringParameterForANestedProperty() {
		assertThatCode(() -> validate("findByAddressCity", String.class)).doesNotThrowAnyException();
	}

	@Test
	void acceptsObjectParameter() {
		assertThatCode(() -> validate("findByFirstname", Object.class)).doesNotThrowAnyException();
	}

	@Test
	void ignoresCollectionParameterOfAnInOperator() {
		assertThatCode(() -> validate("findByAgeIn", Collection.class)).doesNotThrowAnyException();
	}

	private static void validate(String methodName, Class<?> parameterType) {

		Method method = ReflectionUtils.findMethod(SampleRepository.class, methodName, parameterType);
		assertThat(method).as("No method %s(%s)", methodName, parameterType.getSimpleName()).isNotNull();
		PartTree tree = new PartTree(methodName, Person.class);
		PartTreeJpaQuery.validate(tree, new JpaParameters(ParametersSource.of(method)));
	}

	interface SampleRepository extends Repository<Person, Long> {

		List<Person> findByFirstname(Float firstname);

		List<Person> findByFirstname(String firstname);

		List<Person> findByFirstname(Object firstname);

		List<Person> findByFirstnameNot(Float firstname);

		List<Person> findByAge(Long age);

		List<Person> findByAge(String age);

		List<Person> findByAgeIn(Collection<Integer> ages);

		List<Person> findByBirthday(String birthday);

		List<Person> findByStatus(Status status);

		List<Person> findByReference(String reference);

		List<Person> findByCurrency(String currency);

		List<Person> findByAddressCity(String city);
	}

	enum Status {
		ACTIVE, INACTIVE
	}

	static class Address {

		private String city;

		public String getCity() {
			return this.city;
		}
	}

	static class Person {

		private String firstname;
		private int age;
		private LocalDate birthday;
		private Status status;
		private UUID reference;
		private Currency currency;
		private Address address;

		public String getFirstname() {
			return this.firstname;
		}

		public int getAge() {
			return this.age;
		}

		public LocalDate getBirthday() {
			return this.birthday;
		}

		public Status getStatus() {
			return this.status;
		}

		public UUID getReference() {
			return this.reference;
		}

		public Currency getCurrency() {
			return this.currency;
		}

		public Address getAddress() {
			return this.address;
		}
	}
}
