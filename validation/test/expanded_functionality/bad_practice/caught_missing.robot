*** Test Cases ***
Missing Keyword Caught By Try
    TRY
        Missing Never Called
    EXCEPT    *    type=GLOB
        No Operation
    END
