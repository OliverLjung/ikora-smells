*** Test Cases ***
Import try_except
    TRY
        Fail    expected
    EXCEPT    expected
        Import Resource    action.resource
    END
    ${result}=    Resource Marker
    Should Be Equal    ${result}    OK
