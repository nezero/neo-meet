package dev.onemeet.core.time

import kotlinx.datetime.LocalDate
import kotlinx.datetime.number

object AgeCalculator {

    /**
     * Age in whole years on [onDate]. An athlete born on 29 February turns a year older on
     * 1 March in non-leap years.
     */
    fun ageOn(birthDate: LocalDate, onDate: LocalDate): Int {
        require(onDate >= birthDate) { "Date $onDate is before birth date $birthDate" }
        val birthMonth = birthDate.month.number
        val birthDay = birthDate.day
        val (month, day) =
            if (birthMonth == 2 && birthDay == 29 && !isLeapYear(onDate.year)) 3 to 1 else birthMonth to birthDay
        val onMonth = onDate.month.number
        val beforeBirthday = onMonth < month || (onMonth == month && onDate.day < day)
        return onDate.year - birthDate.year - if (beforeBirthday) 1 else 0
    }

    fun isLeapYear(year: Int): Boolean = (year % 4 == 0 && year % 100 != 0) || year % 400 == 0
}
