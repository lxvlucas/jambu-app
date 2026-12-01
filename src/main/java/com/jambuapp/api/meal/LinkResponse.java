package com.jambuapp.api.meal;

import java.net.URI;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

public record LinkResponse(URI url) {}
