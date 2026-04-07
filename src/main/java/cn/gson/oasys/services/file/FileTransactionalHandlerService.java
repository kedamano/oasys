package cn.gson.oasys.services.file;

import cn.gson.oasys.model.dao.filedao.FileListdao;
import cn.gson.oasys.model.dao.filedao.FilePathdao;
import cn.gson.oasys.model.entity.file.FileList;
import cn.gson.oasys.model.entity.file.FilePath;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import javax.transaction.Transactional;
import java.util.List;

/**
 * @author lcl
 * @date 2026/04/07
 * describe:
 */
@Service
public class FileTransactionalHandlerService {

    @Autowired
    private FileListdao fldao;
    @Autowired
    private FilePathdao fpdao;

    /**
     * 根据文件id 将文件放入回收站
     * @param fileids
     */

    @Transactional
    public void trashfile(List<Long> fileids, Long setistrashhowmany, Long userid){
        for (Long fileid : fileids) {
            FileList fileList = fldao.findById(fileid).orElse(null);
            fileList.setFileIstrash(setistrashhowmany);
            if(userid != null){
                fileList.setFpath(null);
            }

            fldao.save(fileList);
        }

    }

    /**
     * 文件还原
     * @param checkfileids
     */
    @Transactional
    public void filereturnback(List<Long> checkfileids,Long userid) {
        FilePath fpath = fpdao.findByParentIdAndPathUserId(1L, userid);
        for (Long checkfileid : checkfileids) {
            FileList fileList = fldao.findById(checkfileid).orElse(null);

            if (userid != null) {
                String name = onlyname(fileList.getFileName(), fpath, fileList.getFileShuffix(), 1, true);
                fileList.setFpath(fpath);
                fileList.setFileName(name);
            }
            fileList.setFileIstrash(0L);
            fldao.save(fileList);
        }

    }

    /**
     * 文件以及路径得同名处理
     * @param name
     * @param filepath
     * @param shuffix
     * @param num
     * @param isfile
     * @return
     */
    public String onlyname(String name, FilePath filepath, String shuffix, int num, boolean isfile) {
        Object f = null;
        if (isfile) {
            f = fldao.findByFileNameAndFpath(name, filepath);
        } else {
            f = fpdao.findByPathNameAndParentId(name, filepath.getId());
        }
        if (f != null) {
            int num2 = num - 1;
            if (shuffix == null) {
                name = name.replace("(" + num2 + ")", "") + "(" + num + ")";
            } else {
                name = name.replace("." + shuffix, "").replace("(" + num2 + ")", "") + "(" + num + ")" + "." + shuffix;
            }
            num += 1;
            return onlyname(name, filepath, shuffix, num, isfile);
        }
        return name;
    }
}
