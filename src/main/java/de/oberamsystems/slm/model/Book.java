package de.oberamsystems.slm.model;

import java.time.LocalDate;

import org.hibernate.annotations.JdbcType;
import org.hibernate.dialect.type.PostgreSQLEnumJdbcType;
import org.jspecify.annotations.Nullable;
import org.springframework.format.annotation.DateTimeFormat;

import jakarta.persistence.*;

@Entity
public class Book {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private @Nullable Long id;
	 @Column(nullable=false, unique=true, length=13) 
	private String isbn;
	private String title;
	private @Nullable String series;
	private int pageCount;
	private float price;
	@Column(name = "buy_date", columnDefinition = "DATE")
	@DateTimeFormat(pattern = "yyyy-MM-dd")
	private @Nullable LocalDate buyDate;
	@Column(name = "last_read", columnDefinition = "DATE")
	@DateTimeFormat(pattern = "yyyy-MM-dd")
	private @Nullable LocalDate lastRead;
	@ManyToOne
	@JoinColumn(name="author_id", referencedColumnName = "id")
	private @Nullable Author author;
	@ManyToOne
	@JoinColumn(name="press_id", referencedColumnName = "id")
	private @Nullable Press press;
	@Enumerated(EnumType.STRING)
	@JdbcType(value = PostgreSQLEnumJdbcType.class)
	private @Nullable BookTypeEnum bookType; // fiction/non-fiction
	@Enumerated(EnumType.STRING)
	@JdbcType(value = PostgreSQLEnumJdbcType.class)
	private @Nullable BookGenreEnum bookGenre; // see compiled list

	public Book() {
	}

	public Book(@Nullable Long id, String isbn, String title, @Nullable String series, int pageCount, float price, @Nullable LocalDate buyDate,
			@Nullable LocalDate lastRead, @Nullable Author author, @Nullable Press press, @Nullable BookTypeEnum bookType, @Nullable BookGenreEnum bookGenre) {
		super();
		this.id = id;
		this.isbn = isbn;
		this.title = title;
		this.series = series;
		this.pageCount = pageCount;
		this.price = price;
		this.buyDate = buyDate;
		this.lastRead = lastRead;
		this.author = author;
		this.press = press;
		this.bookType = bookType;
		this.bookGenre = bookGenre;
	}

	public String getIsbn() {
		return isbn;
	}

	public void setIsbn(String isbn) {
		this.isbn = isbn;
	}

	public String getTitle() {
		return title;
	}

	public void setTitle(String title) {
		this.title = title;
	}

	public @Nullable String getSeries() {
		return series;
	}

	public void setSeries(@Nullable String series) {
		this.series = series;
	}

	public int getPageCount() {
		return pageCount;
	}

	public void setPageCount(int pageCount) {
		this.pageCount = pageCount;
	}

	public float getPrice() {
		return price;
	}

	public void setPrice(float price) {
		this.price = price;
	}

	public @Nullable LocalDate getBuyDate() {
		return buyDate;
	}

	public void setBuyDate(@Nullable LocalDate buyDate) {
		this.buyDate = buyDate;
	}

	public @Nullable LocalDate getLastRead() {
		return lastRead;
	}

	public void setLastRead(@Nullable LocalDate lastRead) {
		this.lastRead = lastRead;
	}

	public @Nullable Author getAuthor() {
		return author;
	}

	public void setAuthor(@Nullable Author author) {
		this.author = author;
	}

	public @Nullable Press getPress() {
		return press;
	}

	public void setPress(@Nullable Press press) {
		this.press = press;
	}

	public @Nullable BookTypeEnum getBookType() {
		return bookType;
	}

	public void setBookType(@Nullable BookTypeEnum bookType) {
		this.bookType = bookType;
	}

	public @Nullable BookGenreEnum getBookGenre() {
		return bookGenre;
	}

	public void setBookGenre(@Nullable BookGenreEnum bookGenre) {
		this.bookGenre = bookGenre;
	}

	public @Nullable Long getId() {
		return id;
	}

	public void setId(@Nullable Long id) {
		this.id = id;
	}
}
