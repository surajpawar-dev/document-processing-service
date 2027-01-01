package com.suraj.groundly.documentprocessing.service.reader;

import java.util.Map;

public record ReadPage(int pageNumber, String text, Map<String, Object> metadata) {}
