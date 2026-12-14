*** Settings ***
Resource    shared/relay.resource
*** Test Cases ***
yaml_nested_comprehension / direct
    ${target}    Evaluate    [x["namespace"] + "." + x["command"] for x in $ROUTES if x["enabled"]][0]
    ${result}    Run Keyword    ${target}
    Should Be Equal    ${result}    ok

yaml_nested_comprehension / forward
    ${target}    Evaluate    [x["namespace"] + "." + x["command"] for x in $ROUTES if x["enabled"]][0]
    ${result}    Relay Keyword    ${target}
    Should Be Equal    ${result}    ok

yaml_nested_comprehension / if
    ${target}    Evaluate    [x["namespace"] + "." + x["command"] for x in $ROUTES if x["enabled"]][0]
    IF    True
        ${result}    Run Keyword    ${target}
        Should Be Equal    ${result}    ok
    END

yaml_nested_comprehension / loop
    ${target}    Evaluate    [x["namespace"] + "." + x["command"] for x in $ROUTES if x["enabled"]][0]
    FOR    ${i}    IN RANGE    1
        ${result}    Run Keyword    ${target}
        Should Be Equal    ${result}    ok
    END

yaml_nested_comprehension / wrapper
    ${target}    Evaluate    [x["namespace"] + "." + x["command"] for x in $ROUTES if x["enabled"]][0]
    ${result}    Run Keyword And Return Status    ${target}
    Should Be True    ${result}

yaml_nested_next / direct
    ${target}    Evaluate    next(x["namespace"] + "." + x["command"] for x in $ROUTES if x["enabled"])
    ${result}    Run Keyword    ${target}
    Should Be Equal    ${result}    ok

yaml_nested_next / forward
    ${target}    Evaluate    next(x["namespace"] + "." + x["command"] for x in $ROUTES if x["enabled"])
    ${result}    Relay Keyword    ${target}
    Should Be Equal    ${result}    ok

yaml_nested_next / if
    ${target}    Evaluate    next(x["namespace"] + "." + x["command"] for x in $ROUTES if x["enabled"])
    IF    True
        ${result}    Run Keyword    ${target}
        Should Be Equal    ${result}    ok
    END

yaml_nested_next / loop
    ${target}    Evaluate    next(x["namespace"] + "." + x["command"] for x in $ROUTES if x["enabled"])
    FOR    ${i}    IN RANGE    1
        ${result}    Run Keyword    ${target}
        Should Be Equal    ${result}    ok
    END

yaml_nested_next / wrapper
    ${target}    Evaluate    next(x["namespace"] + "." + x["command"] for x in $ROUTES if x["enabled"])
    ${result}    Run Keyword And Return Status    ${target}
    Should Be True    ${result}

json_list_format / direct
    ${target}    Evaluate    "{}.{}".format(*$NAME_LIST)
    ${result}    Run Keyword    ${target}
    Should Be Equal    ${result}    ok

json_list_format / forward
    ${target}    Evaluate    "{}.{}".format(*$NAME_LIST)
    ${result}    Relay Keyword    ${target}
    Should Be Equal    ${result}    ok

json_list_format / if
    ${target}    Evaluate    "{}.{}".format(*$NAME_LIST)
    IF    True
        ${result}    Run Keyword    ${target}
        Should Be Equal    ${result}    ok
    END

json_list_format / loop
    ${target}    Evaluate    "{}.{}".format(*$NAME_LIST)
    FOR    ${i}    IN RANGE    1
        ${result}    Run Keyword    ${target}
        Should Be Equal    ${result}    ok
    END

json_list_format / wrapper
    ${target}    Evaluate    "{}.{}".format(*$NAME_LIST)
    ${result}    Run Keyword And Return Status    ${target}
    Should Be True    ${result}

json_copy_pop / direct
    ${target}    Evaluate    (lambda x: x.pop("library") + "." + x.pop("keyword"))($MENU["active"].copy())
    ${result}    Run Keyword    ${target}
    Should Be Equal    ${result}    ok

json_copy_pop / forward
    ${target}    Evaluate    (lambda x: x.pop("library") + "." + x.pop("keyword"))($MENU["active"].copy())
    ${result}    Relay Keyword    ${target}
    Should Be Equal    ${result}    ok

json_copy_pop / if
    ${target}    Evaluate    (lambda x: x.pop("library") + "." + x.pop("keyword"))($MENU["active"].copy())
    IF    True
        ${result}    Run Keyword    ${target}
        Should Be Equal    ${result}    ok
    END

json_copy_pop / loop
    ${target}    Evaluate    (lambda x: x.pop("library") + "." + x.pop("keyword"))($MENU["active"].copy())
    FOR    ${i}    IN RANGE    1
        ${result}    Run Keyword    ${target}
        Should Be Equal    ${result}    ok
    END

json_copy_pop / wrapper
    ${target}    Evaluate    (lambda x: x.pop("library") + "." + x.pop("keyword"))($MENU["active"].copy())
    ${result}    Run Keyword And Return Status    ${target}
    Should Be True    ${result}

yaml_literal_template / direct
    ${target}    Evaluate    "{service}.{command}".format(service=$SERVICE, command=$COMMAND)
    ${result}    Run Keyword    ${target}
    Should Be Equal    ${result}    ok

yaml_literal_template / forward
    ${target}    Evaluate    "{service}.{command}".format(service=$SERVICE, command=$COMMAND)
    ${result}    Relay Keyword    ${target}
    Should Be Equal    ${result}    ok

yaml_literal_template / if
    ${target}    Evaluate    "{service}.{command}".format(service=$SERVICE, command=$COMMAND)
    IF    True
        ${result}    Run Keyword    ${target}
        Should Be Equal    ${result}    ok
    END

yaml_literal_template / loop
    ${target}    Evaluate    "{service}.{command}".format(service=$SERVICE, command=$COMMAND)
    FOR    ${i}    IN RANGE    1
        ${result}    Run Keyword    ${target}
        Should Be Equal    ${result}    ok
    END

yaml_literal_template / wrapper
    ${target}    Evaluate    "{service}.{command}".format(service=$SERVICE, command=$COMMAND)
    ${result}    Run Keyword And Return Status    ${target}
    Should Be True    ${result}

*** Keywords ***
Relay Keyword
    [Arguments]    ${name}
    ${result}    Run Keyword    ${name}
    RETURN    ${result}
