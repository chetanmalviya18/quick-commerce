package com.quickcommerce.order;

import com.quickcommerce.order.cart.CartStore;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

class InMemoryCartStore implements CartStore {
    private final Map<Long, Map<Long, Integer>> carts = new ConcurrentHashMap<>();

    @Override
    public Map<Long, Integer> get(long userId) {
        return new LinkedHashMap<>(carts.getOrDefault(userId, Map.of()));
    }

    @Override
    public void setQuantity(long userId, long productId, int quantity) {
        Map<Long, Integer> cart = carts.computeIfAbsent(userId, id -> new LinkedHashMap<>());
        if (quantity == 0) {
            cart.remove(productId);
        } else {
            cart.put(productId, quantity);
        }
    }

    @Override
    public void clear(long userId) {
        carts.remove(userId);
    }
}