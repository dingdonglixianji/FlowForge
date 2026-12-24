package cn.flowforge;
import java.util.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.*;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice
class Problems {
    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<?> domain(ResponseStatusException e){return response(e.getStatusCode().value(),e.getReason());}

    @ExceptionHandler(DuplicateKeyException.class)
    ResponseEntity<?> duplicate(){return response(409,"邮箱、成员、角色名或资料编码已存在，请检查后重试");}

    @ExceptionHandler({MethodArgumentNotValidException.class,HttpMessageNotReadableException.class,MethodArgumentTypeMismatchException.class})
    ResponseEntity<?> invalid(){return response(400,"请检查必填项、格式及长度");}

    private ResponseEntity<?> response(int status,String message){
        return ResponseEntity.status(status).body(Map.of("code","HTTP_"+status,"message",message,"traceId",UUID.randomUUID()));
    }
}
