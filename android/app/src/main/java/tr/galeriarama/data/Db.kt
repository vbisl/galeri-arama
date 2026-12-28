package tr.galeriarama.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Fts4
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "photos")
data class Photo(@PrimaryKey val id: Long, val dateModified: Long, val vecRow: Int)

/** keys: en olasıdan başlayarak "k12 k57 ..." (kavram kimlikleri); rowid = photos.id */
@Fts4
@Entity(tableName = "tags_fts")
data class Tags(@PrimaryKey @androidx.room.ColumnInfo(name = "rowid") val rowid: Long, val keys: String)

@Dao
interface IndexDao {
    @Query("SELECT * FROM photos") suspend fun photos(): List<Photo>
    @Query("SELECT id FROM photos") fun ids(): Flow<List<Long>>
    @Query("SELECT * FROM photos WHERE id = :id") suspend fun photo(id: Long): Photo?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun put(p: Photo)
    @Insert suspend fun put(t: Tags)
    @Query("DELETE FROM photos WHERE id = :id") suspend fun deletePhoto(id: Long)
    @Query("DELETE FROM tags_fts WHERE rowid = :id") suspend fun deleteTags(id: Long)
    @Query("DELETE FROM photos") suspend fun clearPhotos()
    @Query("DELETE FROM tags_fts") suspend fun clearTags()
    @Query("SELECT rowid, keys FROM tags_fts WHERE tags_fts MATCH :q") suspend fun search(q: String): List<Tags>
    @Query("SELECT rowid, keys FROM tags_fts WHERE rowid = :id") suspend fun tags(id: Long): Tags?

    @Transaction suspend fun save(p: Photo, t: Tags) { put(p); deleteTags(p.id); put(t) }
    @Transaction suspend fun remove(id: Long) { deletePhoto(id); deleteTags(id) }
    @Transaction suspend fun clear() { clearPhotos(); clearTags() }
}

@Database(entities = [Photo::class, Tags::class], version = 1, exportSchema = false)
abstract class Db : RoomDatabase() { abstract fun dao(): IndexDao }
