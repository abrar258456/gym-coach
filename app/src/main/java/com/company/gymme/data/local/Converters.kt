package com.company.gymme.data.local

import androidx.room.TypeConverter
import com.company.gymme.exercise.model.Equipment
import com.company.gymme.profile.model.FocusArea
import com.company.gymme.profile.model.Goal
import com.company.gymme.profile.model.Injury
import java.time.DayOfWeek

/** Sets are stored as comma-separated enum names in declaration order; unknown names are dropped on read. */
class Converters {
    @TypeConverter fun goalsToString(v: Set<Goal>): String = encode(v)
    @TypeConverter fun stringToGoals(s: String): Set<Goal> = decode(s)

    @TypeConverter fun focusAreasToString(v: Set<FocusArea>): String = encode(v)
    @TypeConverter fun stringToFocusAreas(s: String): Set<FocusArea> = decode(s)

    @TypeConverter fun injuriesToString(v: Set<Injury>): String = encode(v)
    @TypeConverter fun stringToInjuries(s: String): Set<Injury> = decode(s)

    @TypeConverter fun daysToString(v: Set<DayOfWeek>): String = encode(v)
    @TypeConverter fun stringToDays(s: String): Set<DayOfWeek> = decode(s)

    @TypeConverter fun equipmentToString(v: Equipment): String = v.name
    @TypeConverter fun stringToEquipment(s: String): Equipment = Equipment.valueOf(s)

    private inline fun <reified E : Enum<E>> encode(v: Set<E>): String =
        enumValues<E>().filter { it in v }.joinToString(",") { it.name }

    private inline fun <reified E : Enum<E>> decode(s: String): Set<E> {
        val names = s.split(',').filter { it.isNotEmpty() }.toSet()
        return enumValues<E>().filter { it.name in names }.toSet()
    }
}
