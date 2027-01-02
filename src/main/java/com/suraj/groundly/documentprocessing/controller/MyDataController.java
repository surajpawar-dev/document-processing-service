package com.suraj.groundly.documentprocessing.controller;

import com.suraj.groundly.documentprocessing.constants.ApplicationConstants;
import com.suraj.groundly.documentprocessing.dto.MyDataDeletion;
import com.suraj.groundly.documentprocessing.dto.MyDataExport;
import com.suraj.groundly.documentprocessing.service.account.MyDataService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The signed-in person's own data: download it, or delete all of it. */
@RestController
@RequestMapping(ApplicationConstants.MY_DATA)
@RequiredArgsConstructor
public class MyDataController {

    private final MyDataService myData;

    @GetMapping
    public ResponseEntity<MyDataExport> export() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(myData.export());
    }

    @DeleteMapping
    public MyDataDeletion delete() {
        return myData.delete();
    }
}
