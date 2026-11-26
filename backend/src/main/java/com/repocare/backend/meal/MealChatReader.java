package com.repocare.backend.meal;

import com.repocare.backend.ai.context.MealContext;
import com.repocare.backend.ai.context.MealNoteContext;
import com.repocare.backend.ai.context.RecentMealReader;
import com.repocare.backend.common.time.RepoCareTime;
import com.repocare.backend.meal.dto.MealAnalysisStatus;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * AI Chat's view of the user's meals: the existing UID-scoped meals list query (no new query or index), then in memory
 * the COMPLETED meals of the last 7 days, at most 10, newest first. Each meal carries its date, meal name, stored
 * categories and stored note keys only: never the image, food names, nutrition summary or any other AI text.
 */
@Component
@Profile("!test")
class MealChatReader implements RecentMealReader {

    private final MealStore store;
    private final Clock clock;

    @Autowired
    MealChatReader(MealStore store) {
        this(store, Clock.systemUTC());
    }

    MealChatReader(MealStore store, Clock clock) {
        this.store = store;
        this.clock = clock;
    }

    @Override
    public List<MealContext> recentMeals(String uid) {
        Instant since = clock.instant().minus(RECENT_DAYS, ChronoUnit.DAYS);
        return store.list(uid).stream()
                .filter(meal -> meal.status() == MealAnalysisStatus.COMPLETED)
                .filter(meal -> !meal.createdAt().isBefore(since))
                .limit(MAX_RECENT_MEALS)
                .map(MealChatReader::toContext)
                .toList();
    }

    @Override
    public Optional<MealContext> meal(String uid, String mealId) {
        return store.find(uid, mealId)
                .map(MealStore.OwnedMeal::meal)
                .filter(meal -> meal.status() == MealAnalysisStatus.COMPLETED)
                .map(MealChatReader::toContext);
    }

    private static MealContext toContext(MealRecord meal) {
        List<MealNoteContext> notes = meal.notesStatus() == MealRecord.NotesStatus.EVALUATED
                ? meal.notes().stream()
                        .map(note -> new MealNoteContext(note.key(), note.biomarker(), note.flag(), note.reportDate(),
                                note.standardRange()))
                        .toList()
                : List.of();
        return new MealContext(meal.mealId(), LocalDate.ofInstant(meal.createdAt(), RepoCareTime.BUSINESS_ZONE),
                meal.mealName(),
                meal.detectedFoods().stream().map(MealRecord.StoredFood::category).filter(Objects::nonNull)
                        .map(Enum::name).distinct().toList(),
                notes);
    }
}
