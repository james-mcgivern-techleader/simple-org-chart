package com.jm.simpleorgchart.orgchart.image;

public interface GraphvizRenderer {
	byte[] render(byte[] dot);
	String version();
}
