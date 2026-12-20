package com.cachelab.store.cache;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Lesson 1.10: a small LRU cache written by hand, to see how "least recently used" works inside.
 * Learning code only: the app doesn't use it. Redis does LRU for us, and phase 3 uses Caffeine.
 *
 * Two structures work together:
 *   HashMap            → find any entry by key in one step, O(1)
 *   doubly linked list → keeps entries in "recently used" order, O(1) to move or remove one
 *
 *   head ⇄ [most recent] ⇄ ... ⇄ [least recent] ⇄ tail
 *
 * Every get/put moves the entry to the front. When the cache is full, the entry next to `tail`
 * (the one nobody has used for the longest time) is evicted.
 */
public class LruCache<K, V> {

    private final int capacity;
    private final Map<K, Node<K, V>> index = new HashMap<>();
    private final Node<K, V> head = new Node<>(null, null);   // dummy node on the "newest" side
    private final Node<K, V> tail = new Node<>(null, null);   // dummy node on the "oldest" side

    public LruCache(int capacity) {
        if (capacity < 1) {
            throw new IllegalArgumentException("Capacity must be at least 1");
        }
        this.capacity = capacity;
        head.next = tail;
        tail.prev = head;
    }

    /** Hit → the value, and the entry becomes the most recently used. Miss → empty. */
    public synchronized Optional<V> get(K key) {
        Node<K, V> node = index.get(key);
        if (node == null) {
            return Optional.empty();
        }
        moveToFront(node);
        return Optional.of(node.value);
    }

    /** Adds or replaces a value. If the cache is full, the least recently used entry is evicted first. */
    public synchronized void put(K key, V value) {
        Objects.requireNonNull(value, "value must not be null");
        Node<K, V> existing = index.get(key);
        if (existing != null) {
            existing.value = value;
            moveToFront(existing);
            return;
        }
        if (index.size() == capacity) {
            Node<K, V> leastRecent = tail.prev;
            unlink(leastRecent);
            index.remove(leastRecent.key);
        }
        Node<K, V> node = new Node<>(key, value);
        addToFront(node);
        index.put(key, node);
    }

    public synchronized int size() {
        return index.size();
    }

    /** For tests and learning: the keys from most to least recently used. */
    public synchronized List<K> keysMostRecentFirst() {
        List<K> keys = new ArrayList<>();
        for (Node<K, V> node = head.next; node != tail; node = node.next) {
            keys.add(node.key);
        }
        return keys;
    }

    private void moveToFront(Node<K, V> node) {
        unlink(node);
        addToFront(node);
    }

    private void addToFront(Node<K, V> node) {
        node.prev = head;
        node.next = head.next;
        head.next.prev = node;
        head.next = node;
    }

    private void unlink(Node<K, V> node) {
        node.prev.next = node.next;
        node.next.prev = node.prev;
    }

    private static final class Node<K, V> {
        private final K key;
        private V value;
        private Node<K, V> prev;
        private Node<K, V> next;

        private Node(K key, V value) {
            this.key = key;
            this.value = value;
        }
    }
}
