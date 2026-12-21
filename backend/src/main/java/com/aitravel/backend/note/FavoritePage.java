package com.aitravel.backend.note;

import java.util.List;

public record FavoritePage(List<FavoriteItem> items, int page, int size, boolean hasMore) {
}
