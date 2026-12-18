/*
 * Copyright 2016-present the original author or authors.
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
import static org.mockito.Mockito.*;
import static org.springframework.data.jpa.support.EntityManagerTestUtils.*;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.Tuple;

import java.lang.reflect.Method;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.springframework.beans.factory.BeanFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.sample.Role;
import org.springframework.data.jpa.domain.sample.User;
import org.springframework.data.jpa.provider.PersistenceProvider;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.projection.SpelAwareProxyProjectionFactory;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.core.support.DefaultRepositoryMetadata;
import org.springframework.data.repository.query.ValueExpressionDelegate;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;

/**
 * Integration tests for {@link AbstractStringBasedJpaQuery}.
 *
 * @author Oliver Gierke
 * @author Greg Turnquist
 * @author Sunmok You
 * @soundtrack Henrik Freischlader Trio - Nobody Else To Blame (Openness)
 */
@ExtendWith(SpringExtension.class)
@ContextConfiguration("classpath:hibernate-infrastructure.xml")
class AbstractStringBasedJpaQueryIntegrationTests {

	private static final JpaQueryConfiguration CONFIG = new JpaQueryConfiguration(QueryRewriterProvider.simple(),
			QueryEnhancerSelector.DEFAULT_SELECTOR, ValueExpressionDelegate.create(), EscapeCharacter.DEFAULT);

	@PersistenceContext EntityManager em;

	@Autowired BeanFactory beanFactory;

	@Test // DATAJPA-885
	void createsNormalQueryForJpaManagedReturnTypes() throws Exception {

		EntityManager mock = mock(EntityManager.class);
		when(mock.getDelegate()).thenReturn(mock);
		when(mock.getEntityManagerFactory()).thenReturn(em.getEntityManagerFactory());
		when(mock.getMetamodel()).thenReturn(em.getMetamodel());

		JpaQueryMethod method = getMethod("findRolesByEmailAddress", String.class);
		AbstractStringBasedJpaQuery jpaQuery = new SimpleJpaQuery(method, mock, method.getRequiredDeclaredQuery(), null,
				CONFIG);

		jpaQuery.createJpaQuery(method.getRequiredDeclaredQuery(), Sort.unsorted(), null,
				method.getResultProcessor().getReturnedType());

		verifyCreateQuery(verify(mock, times(1)), anyString());
		verify(mock, times(0)).createQuery(anyString(), eq(Tuple.class));
	}

	@Test // GH-4455
	void validatesDerivedCountQueryForSubqueryWithLimit() throws Exception {

		JpaQueryMethod method = getMethod("findWithLimitedSubquery", Pageable.class);

		assertThatNoException()
				.isThrownBy(() -> new SimpleJpaQuery(method, em, method.getRequiredDeclaredQuery(), null, CONFIG));
	}

	private JpaQueryMethod getMethod(String name, Class<?>... parameterTypes) throws Exception {

		Method method = SampleRepository.class.getMethod(name, parameterTypes);
		PersistenceProvider persistenceProvider = PersistenceProvider.fromEntityManager(em);

		return new JpaQueryMethod(method, new DefaultRepositoryMetadata(SampleRepository.class),
				new SpelAwareProxyProjectionFactory(), persistenceProvider);
	}

	interface SampleRepository extends Repository<User, Integer> {

		@Query("select u.roles from User u where u.emailAddress = ?1")
		Set<Role> findRolesByEmailAddress(String emailAddress);

		@Query("select u from User u where u.id in (select v.id from User v order by v.age desc limit 3)")
		Page<User> findWithLimitedSubquery(Pageable pageable);
	}
}
