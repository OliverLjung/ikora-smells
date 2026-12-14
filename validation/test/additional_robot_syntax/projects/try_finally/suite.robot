*** Test Cases ***
Import try_finally
    TRY
        No Operation
    FINALLY
        Import Resource    action.resource
    END
    ${result}=    Resource Marker
    Should Be Equal    ${result}    OK
