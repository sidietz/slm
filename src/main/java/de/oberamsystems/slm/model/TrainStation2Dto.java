package de.oberamsystems.slm.model;

import org.jspecify.annotations.Nullable;

public class TrainStation2Dto {

	private @Nullable Long id;
	private @Nullable String ds100;
	private @Nullable String name;
	private @Nullable Long lineId;

	public TrainStation2Dto() {
	}

	public TrainStation2Dto(@Nullable Long id, @Nullable String ds100, @Nullable String name) {
		this.id = id;
		this.ds100 = ds100;
		this.name = name;
	}

	public @Nullable String getDs100() {
		return ds100;
	}

	public void setDs100(@Nullable String ds100) {
		this.ds100 = ds100;
	}

	public @Nullable String getName() {
		return name;
	}

	public void setName(@Nullable String name) {
		this.name = name;
	}

	public @Nullable Long getId() {
		return id;
	}

	public void setId(@Nullable Long id) {
		this.id = id;
	}

	public @Nullable Long getLineId() {
		return lineId;
	}

	public void setLineId(@Nullable Long lineId) {
		this.lineId = lineId;
	}
}
