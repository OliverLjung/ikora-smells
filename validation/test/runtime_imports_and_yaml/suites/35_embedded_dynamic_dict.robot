*** Settings ***
Resource    ../shared/nested/actions.resource
*** Test Cases ***
35_embedded_dynamic_dict
    &{d}    Create Dictionary    part=foo
    Run Keyword    Check System Something ${{$d["part"].upper()}}
*** Keywords ***
tools/do_thing
    No Operation
