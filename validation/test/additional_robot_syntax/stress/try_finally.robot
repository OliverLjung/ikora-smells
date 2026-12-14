*** Test Cases ***
Budget try_finally
    ${target}=    Set Variable    Target Action
    @{items}=    Create List    Target Action
    @{many}=    Create List    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x
    FOR    ${a}    IN RANGE    32
        FOR    ${b}    IN RANGE    32
            TRY
                ${x}=    Set Variable    ${target}
            FINALLY
                No Operation
            END
            TRY
                ${x}=    Set Variable    ${target}
            FINALLY
                No Operation
            END
            TRY
                ${x}=    Set Variable    ${target}
            FINALLY
                No Operation
            END
            TRY
                ${x}=    Set Variable    ${target}
            FINALLY
                No Operation
            END
            TRY
                ${x}=    Set Variable    ${target}
            FINALLY
                No Operation
            END
            TRY
                ${x}=    Set Variable    ${target}
            FINALLY
                No Operation
            END
            TRY
                ${x}=    Set Variable    ${target}
            FINALLY
                No Operation
            END
            TRY
                ${x}=    Set Variable    ${target}
            FINALLY
                No Operation
            END
            TRY
                ${x}=    Set Variable    ${target}
            FINALLY
                No Operation
            END
            TRY
                ${x}=    Set Variable    ${target}
            FINALLY
                No Operation
            END
            TRY
                ${x}=    Set Variable    ${target}
            FINALLY
                No Operation
            END
            TRY
                ${x}=    Set Variable    ${target}
            FINALLY
                No Operation
            END
            Run Keyword    ${target}
        END
    END
*** Keywords ***
Target Action
    No Operation
