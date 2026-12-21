package com.aitravel.backend.note;

import java.util.List;

public record FavoriteCatalog(long allCount, long uncategorizedCount, List<FavoriteCategory> categories) {
}
