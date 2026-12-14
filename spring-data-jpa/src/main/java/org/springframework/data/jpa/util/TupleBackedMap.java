/*
 * Copyright 2025-present the original author or authors.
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

import jakarta.persistence.Tuple;
import jakarta.persistence.TupleElement;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.metamodel.Attribute;
import jakarta.persistence.metamodel.Bindable;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;

import org.jspecify.annotations.Nullable;
import org.springframework.data.util.Lazy;
import org.springframework.jdbc.support.JdbcUtils;

/**
 * Read-only {@link Map} view of a {@link Tuple}. Tuple elements are exposed by their alias. Unaliased attribute paths
 * are exposed by their dotted property path relative to the query root (e.g. {@code u.manager.firstname} as
 * {@code manager.firstname}) unless the name is already taken. Other unaliased elements, such as function calls or root
 * entities, are not exposed.
 *
 * @author Jens Schauder
 * @author JungKyun Ryu
 * @author Christoph Strobl
 * @since 4.0
 */
public class TupleBackedMap implements Map<String, Object> {

	private static final String UNMODIFIABLE_MESSAGE = "A TupleBackedMap cannot be modified";

	private final Lazy<TupleColumns> columns;

	public TupleBackedMap(Tuple tuple) {
		this.columns = Lazy.of(() -> new TupleColumns(tuple));
	}

	/**
	 * Creates an underscore-aware {@link Tuple} wrapper applying {@link JdbcUtils#convertPropertyNameToUnderscoreName}
	 * conversion to leniently look up properties from query results whose columns follow snake-case syntax.
	 *
	 * @param delegate the tuple to wrap.
	 * @return
	 */
	public static Tuple underscoreAware(Tuple delegate) {
		return new FallbackTupleWrapper(delegate);
	}

	@Override
	public int size() {
		return keySet().size();
	}

	@Override
	public boolean isEmpty() {
		return keySet().isEmpty();
	}

	/**
	 * Returns {@literal false} if the key is not a {@code String} or cannot be resolved against the backing
	 * {@link Tuple}. Keys resolving to a {@literal null} value are contained.
	 *
	 * @param key the key to look up.
	 * @return {@literal true} if the key resolves against the backing {@link Tuple}.
	 */
	@Override
	public boolean containsKey(Object key) {
		return key instanceof String name && columns.get().hasValueFor(name);
	}

	@Override
	public boolean containsValue(Object value) {
		return resolvedValuesMap().containsValue(value);
	}

	/**
	 * Returns {@literal null} if the key is not a {@code String} or cannot be resolved against the backing
	 * {@link Tuple}.
	 *
	 * @param key the key to look up.
	 * @return the value of the backing {@link Tuple}, can be {@literal null}.
	 */
	@Override
	public @Nullable Object get(Object key) {

		if (!(key instanceof String name)) {
			return null;
		}

		Object value = getColumns().lookup(name);
		return value != TupleColumns.MISSING ? value : null;
	}

	@Override
	public Object put(String key, Object value) {
		throw new UnsupportedOperationException(UNMODIFIABLE_MESSAGE);
	}

	@Override
	public Object remove(Object key) {
		throw new UnsupportedOperationException(UNMODIFIABLE_MESSAGE);
	}

	@Override
	public void putAll(Map<? extends String, ?> m) {
		throw new UnsupportedOperationException(UNMODIFIABLE_MESSAGE);
	}

	@Override
	public void clear() {
		throw new UnsupportedOperationException(UNMODIFIABLE_MESSAGE);
	}

	@Override
	public Set<String> keySet() {
		return Collections.unmodifiableSet(getColumns().keys());
	}

	@Override
	public Collection<Object> values() {
		return resolvedValuesMap().values();
	}

	@Override
	public Set<Entry<String, Object>> entrySet() {
		return resolvedValuesMap().entrySet();
	}

	private Map<String, @Nullable Object> resolvedValuesMap() {
		return getColumns().getResolvedValuesMap();
	}

	private TupleColumns getColumns() {
		return columns.get();
	}

	/**
	 * Resolves keys against the backing {@link Tuple}. Inferred property paths are computed on the first provider miss or
	 * when keys are requested. Values are resolved once when enumerated.
	 */
	private static final class TupleColumns {

		static final Object MISSING = new Object();

		private final Tuple source;
		private final List<TupleElement<?>> elements;
		private final boolean positional;
		private @Nullable MapKeys exposedKeys;
		private @Nullable Map<String, @Nullable Object> resolvedColumnValues;

		TupleColumns(Tuple tuple) {

			this.source = tuple;
			this.elements = tuple.getElements();
			this.positional = elements.size() == tuple.toArray().length;
		}

		/**
		 * Resolves {@code name} by exact alias, provider lookup and inferred property path, in that order.
		 *
		 * @return the value, or {@link #MISSING} if the name cannot be resolved.
		 */
		@Nullable
		Object lookup(String name) {

			if (resolvedColumnValues != null) {

				Object value = resolvedColumnValues.getOrDefault(name, MISSING);
				return value != MISSING ? value : lookupByProvider(name);
			}

			int index = getIndexForAlias(name);
			if (index != -1) {
				return source.get(index);
			}

			try {
				return source.get(name);
			} catch (IllegalArgumentException e) {

				int pathIndex = exposedKeys().indexOf(name);
				return pathIndex != -1 ? source.get(pathIndex) : MISSING;
			}
		}

		private @Nullable Object lookupByProvider(String name) {

			try {
				return source.get(name);
			} catch (IllegalArgumentException e) {
				return MISSING;
			}
		}

		boolean hasValueFor(String name) {
			return lookup(name) != TupleColumns.MISSING;
		}

		/**
		 * @return exposed keys in order, explicit aliases first, without reading values.
		 */
		Set<String> keys() {
			return exposedKeys().getKeys();
		}

		/**
		 * @return exposed keys in order and their values.
		 */
		Map<String, @Nullable Object> getResolvedValuesMap() {

			if (resolvedColumnValues == null) {
				resolvedColumnValues = resolveColumnValues();
			}

			return resolvedColumnValues;
		}

		private Map<String, @Nullable Object> resolveColumnValues() {

			Set<String> keys = keys();
			Map<String, @Nullable Object> values = new LinkedHashMap<>(keys.size());
			keys.forEach(key -> values.put(key, lookup(key)));
			return Collections.unmodifiableMap(values);
		}

		private int getIndexForAlias(String name) {

			if (positional) {
				for (int i = 0; i < elements.size(); i++) {
					if (name.equals(elements.get(i).getAlias())) {
						return i;
					}
				}
			}

			return -1;
		}

		private MapKeys exposedKeys() {

			if (exposedKeys == null) {
				exposedKeys = createExposedKeys();
			}

			return exposedKeys;
		}

		private MapKeys createExposedKeys() {

			Set<String> aliases = new LinkedHashSet<>(elements.size());
			for (TupleElement<?> element : elements) {
				if (element.getAlias() != null) {
					aliases.add(element.getAlias());
				}
			}

			if (!positional) {
				return new MapKeys(aliases, Map.of());
			}

			Map<String, Integer> pathIndexMap = new LinkedHashMap<>();
			for (int i = 0; i < elements.size(); i++) {
				if (elements.get(i).getAlias() == null && elements.get(i) instanceof Path<?> path) {
					String dotPath = toDotPath(path);
					if (dotPath != null && !aliases.contains(dotPath)) {
						pathIndexMap.putIfAbsent(dotPath, i);
					}
				}
			}

			return new MapKeys(aliases, pathIndexMap);
		}

		private static @Nullable String toDotPath(Path<?> path) {

			String dotPath = null;
			Path<?> current = path;

			while (!(current instanceof Root<?>)) {

				if (current == null || !(model(current) instanceof Attribute<?, ?> attribute)) {
					return null;
				}

				dotPath = dotPath == null ? attribute.getName() : attribute.getName() + "." + dotPath;
				current = current.getParentPath();
			}

			return dotPath;
		}

		private static @Nullable Bindable<?> model(Path<?> path) {

			try {
				return path.getModel();
			} catch (RuntimeException e) {
				return null;
			}
		}

		private static final class MapKeys {

			private final Set<String> keys;
			private final Map<String, Integer> pathIndexMap;

			MapKeys(Set<String> aliases, Map<String, Integer> pathIndexMap) {

				this.pathIndexMap = pathIndexMap;

				this.keys = new LinkedHashSet<>(aliases);
				this.keys.addAll(pathIndexMap.keySet());
			}

			/**
			 * @return exposed keys in order, explicit aliases first.
			 */
			Set<String> getKeys() {
				return keys;
			}

			/**
			 * @return the tuple position of the inferred property path, or {@literal -1} if {@code name} is not one.
			 */
			int indexOf(String name) {
				return pathIndexMap.getOrDefault(name, -1);
			}
		}
	}

	static class FallbackTupleWrapper implements Tuple {

		private final Tuple delegate;
		private final UnaryOperator<String> fallbackNameTransformer = JdbcUtils::convertPropertyNameToUnderscoreName;

		FallbackTupleWrapper(Tuple delegate) {
			this.delegate = delegate;
		}

		@Override
		public <X> X get(TupleElement<X> tupleElement) {
			return get(tupleElement.getAlias(), tupleElement.getJavaType());
		}

		@Override
		public <X> X get(String s, Class<X> type) {
			try {
				return delegate.get(s, type);
			} catch (IllegalArgumentException original) {
				try {
					return delegate.get(fallbackNameTransformer.apply(s), type);
				} catch (IllegalArgumentException next) {
					original.addSuppressed(next);
					throw original;
				}
			}
		}

		@Override
		public Object get(String s) {
			try {
				return delegate.get(s);
			} catch (IllegalArgumentException original) {
				try {
					return delegate.get(fallbackNameTransformer.apply(s));
				} catch (IllegalArgumentException next) {
					original.addSuppressed(next);
					throw original;
				}
			}
		}

		@Override
		public <X> X get(int i, Class<X> aClass) {
			return delegate.get(i, aClass);
		}

		@Override
		public Object get(int i) {
			return delegate.get(i);
		}

		@Override
		public Object[] toArray() {
			return delegate.toArray();
		}

		@Override
		public List<TupleElement<?>> getElements() {
			return delegate.getElements();
		}
	}
}
