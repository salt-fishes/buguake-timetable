package com.buguake.timetable.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        TimetableEntity::class, CourseEntity::class, ScheduleEntryEntity::class,
        ComboScheduleRuleEntity::class, OtherCourseEntity::class,
    ],
    version = 9,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun scheduleDao(): ScheduleDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        /**
         * 3 → 4：引入多课表。
         * - 新建 timetables 表，并插入默认课表 id=1（startMillis=0 哨兵，
         *   首启由 SettingsRepository 从旧偏好回填开学日/周数）
         * - courses 增加 timetableId 列（默认 1，历史数据全部归入默认课表）
         * - 唯一索引 name → (timetableId, name)：同名课程允许跨课表
         */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS `timetables` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `startMillis` INTEGER NOT NULL,
                        `totalWeeks` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL)"""
                )
                db.execSQL(
                    """INSERT INTO `timetables` (`id`, `name`, `startMillis`, `totalWeeks`, `createdAt`)
                        VALUES (1, '我的课表', 0, 17, 0)"""
                )
                db.execSQL("ALTER TABLE `courses` ADD COLUMN `timetableId` INTEGER NOT NULL DEFAULT 1")
                db.execSQL("DROP INDEX IF EXISTS `index_courses_name`")
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_courses_timetableId_name` " +
                        "ON `courses` (`timetableId`, `name`)"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_courses_timetableId` ON `courses` (`timetableId`)")
            }
        }

        /** 4 → 5：作息时间下沉到每张课表（0/空 = 未单独设置，继承全局偏好）。 */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `timetables` ADD COLUMN `sectionsPerDay` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `timetables` ADD COLUMN `sectionTimesCsv` TEXT NOT NULL DEFAULT ''")
            }
        }

        /**
         * 5 → 6：教务网页导入的模型扩展。
         * - courses + remark（课程备注，≤300 字）
         * - schedule_entries + isCustomTime/customStartTime/customEndTime（自定义时间段课次）
         */
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `courses` ADD COLUMN `remark` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `schedule_entries` ADD COLUMN `isCustomTime` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `schedule_entries` ADD COLUMN `customStartTime` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `schedule_entries` ADD COLUMN `customEndTime` TEXT NOT NULL DEFAULT ''")
            }
        }

        /**
         * 6 → 7：组合作息（拾光 saveComboSchedule）——按日期范围切换公共作息。
         */
        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS `combo_schedule_rules` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `timetableId` INTEGER NOT NULL,
                        `comboName` TEXT NOT NULL,
                        `ruleName` TEXT NOT NULL,
                        `startDate` TEXT NOT NULL,
                        `endDate` TEXT NOT NULL,
                        `defaultClassDuration` INTEGER NOT NULL DEFAULT 45,
                        `defaultBreakDuration` INTEGER NOT NULL DEFAULT 10,
                        `sectionTimesCsv` TEXT NOT NULL,
                        `sortOrder` INTEGER NOT NULL,
                        FOREIGN KEY(`timetableId`) REFERENCES `timetables`(`id`)
                            ON UPDATE NO ACTION ON DELETE CASCADE)"""
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_combo_schedule_rules_timetableId` " +
                        "ON `combo_schedule_rules` (`timetableId`)"
                )
            }
        }

        /** 7 → 8：无固定时间的「其他课程」（实践课/课程设计等），按课表作用域存储。 */
        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS `other_courses` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `timetableId` INTEGER NOT NULL,
                        `name` TEXT NOT NULL,
                        `teacher` TEXT NOT NULL,
                        `weekDesc` TEXT NOT NULL,
                        `sortOrder` INTEGER NOT NULL,
                        FOREIGN KEY(`timetableId`) REFERENCES `timetables`(`id`)
                            ON UPDATE NO ACTION ON DELETE CASCADE)"""
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_other_courses_timetableId` " +
                        "ON `other_courses` (`timetableId`)"
                )
            }
        }

        /** 8 → 9：其他课程增加结构化周次列（旧数据留空，展示时回退解析 weekDesc）。 */
        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `other_courses` ADD COLUMN `weeksCsv` TEXT NOT NULL DEFAULT ''")
            }
        }

        fun getInstance(context: Context): AppDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "composeapp.db"
                )
                    .addMigrations(
                        MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7,
                        MIGRATION_7_8, MIGRATION_8_9,
                    )
                    .build().also { INSTANCE = it }
            }
    }
}
