#!/usr/bin/env groovy
/* groovylint-disable DuplicateStringLiteral */

def build_node = 'conmod_baseline_build && dsu16 && conmod'
def stash_name = 'build-properties'

def workspace
def properties_file = "${env.JOB_BASE_NAME}.properties"
String stashName = 'build-properties'

// Git
def checkout_to
def checkout_to_conmod
def clone_timeout_minutes = 30

// telematics-cm
def devel_branch = (params.DEVEL_BRANCH) ? params.DEVEL_BRANCH : 'conmod-cm'
def remote = 'buic-scm:p1/project/common/telematics-cm'
def credentials = 'f5612192-0817-422a-a13f-db929e0bd784'

// conmod-cm
def conmod_devel_branch = (params.CONMOD_CM_BRANCH) ? params.CONMOD_CM_BRANCH : 'master'
def conmod_remote = 'buic-scm:p1/project/common/conmod-cm'

def env_list = [
/* From environment */
    "JOB_BASE_NAME=${env.JOB_BASE_NAME}",
    "BUILD_LOG_URL=${env.BUILD_URL}",
    "BUILD_NUMBER=${env.BUILD_NUMBER}",
    "BASELINE_NAME=${env.BASELINE_NAME}",
    "JENKINS_HOME=${env.JENKINS_HOME}",
    "JOB_BASE_NAME=${env.JOB_BASE_NAME}",
    "JOB_NAME=${env.JOB_NAME}",
    "JOB_URL=${env.JOB_URL}",
/* From build parameters */
    "BASE_VERSION=${params.BASE_VERSION}",
    "RELEASE_ID=${params.RELEASE_ID}",
    "CAS_TARGET_HW=${params.CAS_TARGET_HW}",
    "BASELINE_VERSION=${params.BASELINE_VERSION}",
    "PREVIOUS_BASELINE=${params.PREVIOUS_BASELINE}",
    "PROJECT=${params.PROJECT}",
/*  Default KW Params */
    'KLOCWORK_PROJECT=ConMod_Conti_Pckgs_sa515m_3y',
    'KLOCWORK_SERVER=kw-vni-otp.contiwan.com:8092', // TODO: update, probably kw-vni-otp.automotive-wan.com:8092
]

node(build_node) {
    workspace = util.getWorkspace()
    checkout_to = "${workspace}/.launchers"
    checkout_to_conmod = "${checkout_to}/conmod-cm"
    parsing_rule_path = "${checkout_to}/config/parsing/subaru"

    deleteDir()   /* Cleaning for Next Execution */

    try {
        timestamps {
            sh "touch ${workspace}/$properties_file"
            //***********************************************/
            checkout([
                    $class: 'GitSCM',
                        branches: [[name: "${devel_branch}"]],
                        userRemoteConfigs: [[url: "${remote}", credentialsId: "${credentials}"]],
                        extensions: [
                        [
                            $class: 'CloneOption',
                            depth: 0, noTags: true,
                            reference: '',
                            shallow: true,
                            timeout: clone_timeout_minutes
                        ],
                        [$class: 'RelativeTargetDirectory', relativeTargetDir: "${checkout_to}"],
                    ],
                ]
            )
            // conmod-cm -> .launchers/conmod-cm
            checkout([
                $class: 'GitSCM',
                    branches: [[name: "${conmod_devel_branch}"]],
                    userRemoteConfigs: [[url: "${conmod_remote}", credentialsId: "${credentials}"]],
                    extensions: [
                        [
                            $class: 'CloneOption',
                            depth: 0, noTags: true,
                            reference: '',
                            shallow: true,
                            timeout: clone_timeout_minutes
                        ],
                        [$class: 'RelativeTargetDirectory', relativeTargetDir: "${checkout_to_conmod}"],
                    ],
                ]
            )
            /***********************************************/
            stage_name = 'Build'
            /***********************************************/
            stage("${stage_name}")
            {
                env_list.add('WORKSPACE=' + workspace)
                withEnv(env_list)
                {
                    // Preparing Build Area
                    sh("repo init -u buic-scm:p1/project/otp/manifest -b ${env.BASELINE_VERSION} -g all --quiet --repo-branch=stable-conti --repo-url=buic-scm:IIC_SW_Tools/git-repo --no-repo-verify")
                    sh('repo sync -j4 --force-sync --force-broken --quiet')
                    sh("make CAS_TARGET_HW=${env.CAS_TARGET_HW}")

                    save_environment(workspace, properties_file, stash_name)
                    env_list = update_environment(stash_name, properties_file, env_list)
                } /* withEnv */
            } /* stage */
            /***********************************************/
            stage_name = 'Klocwork'
            stage("${stage_name}")
            {
                env_list.add('WORKSPACE=' + workspace)
                save_environment(workspace, properties_file, stashName)
                env_list = update_environment(stashName, properties_file, env_list)
                withEnv(env_list)
                {
                    if ("${env.KLOCWORK_PROJECT}" == 'null' || "${env.KLOCWORK_SERVER}" == 'null') {
                        error 'KLOCWORK_PROJECT and KLOCWORK_SERVER need to be defined'
                    }
                    sh("echo ${workspace}")
                    sh("bash ${checkout_to}/linux/pipeline/HTP_BASE_KLOCWORK.sh ${env.WORKSPACE} ${env.RELEASE_ID} ${env.BASELINE_VERSION} ${env.BASE_VERSION} ${env.CAS_TARGET_HW} ${env.BASELINE_VERSION} ${env.PREVIOUS_BASELINE} true ${env.BUILD_NUMBER} ${env.KLOCWORK_PROJECT} ${env.KLOCWORK_SERVER}")
                    sh("python3 ${checkout_to}/klocwork_report_issues.py ${env.KLOCWORK_SERVER} ${env.RELEASE_ID} ${env.BASELINE_VERSION} ${env.KLOCWORK_PROJECT} false ${env.PREVIOUS_BASELINE}")
                } /* withEnv */
            } /* check stage */
        }
    } catch (err) {
        currentBuild.result = 'FAILURE'
        env_list = update_list("BUILD_NOTES=Failed_on_${stage_name}", env_list)
    } finally {
        save_environment(workspace, properties_file, stashName)
        env_list = update_environment(stashName, properties_file, env_list)
        withEnv(env_list)
        {
            currentBuild.description = "${env.BASELINE_VERSION}"
            //step([$class: 'LogParserPublisher', failBuildOnError: true, projectRulePath: "${parsing_rule_path}", unstableOnWarning: false, useProjectRule: true])
        } /* withEnv */
    } /* finally */

    deleteDir()   /* Cleaning for Next Execution */
}

/*
 * Method definition
 */
def update_list(String element, List env_list) {
    // Scripts not permitted to use method java.util.List set
    // Scripts not permitted to use DefaultGroovyMethods each | eachWithIndex
    env_list_clone = []

    def found = false
    def element_key = element.tokenize('=').getAt(0)
    def element_value = element.tokenize('=').getAt(1)

    for (env in env_list) {
        def env_key = env.tokenize('=').getAt(0)
        def env_value = env.tokenize('=').getAt(1)

        if (!found && element_key == env_key) {
            found = true
            if (element_value != env_value) {
                print "INFO: overwriting list element ${env_key}"
                echo "'${env_value}' --> '${element_value}'"
                env_value = element_value
                // Scripts not permitted to use method java.util.Map remove
                //  properties_map.remove(element_key)
            }
        }
        env_list_clone.add("${env_key}=${env_value}")
    } /* for */

    if (!found ) {
        echo "Add new element ${element}"
        env_list_clone.add(element)
    } /* if not updated  */

    echo env_list_clone.toString()
    return env_list_clone
} /* update_list */

def save_environment(String workspace, String propertiesFile, String stashName) {
    // This helps in case the workspace is different for the job
    // e.g: concurrent executions
    sh("[ -e ./${propertiesFile} ] || cp -vf ${workspace}/${propertiesFile} .")
    stash includes: '*.properties', name: stashName
} /* save_environment */

def update_environment(String stashName, String properties_file, ArrayList env_list) {
    /*
        Merges the env_list with the contents of the unstashed properties file
    */

    // is there a way to get the unstashed files in a String/List?
    unstash "${stashName}"

    /* parse a pseudo properties_map from a file */
    def properties = readFile("${properties_file}").tokenize('\n')

    // Scripts not permitted to use method java.util.List set
    // Scripts not permitted to use DefaultGroovyMethods each | eachWithIndex
    env_list_clone = []
    for (element in env_list) {
        def element_key = element.tokenize('=')[0]
        def element_value = element.tokenize('=')[1]

        for (property in properties) {
            def property_key = property.tokenize('=')[0]
            def property_value = property.tokenize('=')[1]

            // Check for null
            property_value = property_value ?: ' '

            if (element_key == property_key && element_value != property_value) {
                echo "INFO: overwriting property ${property_key}"
                echo "'${element_value}' --> '${property_value}'"
                element_value = property_value
                // Scripts not permitted to use method java.util.Map remove
                //  properties_map.remove(element_key)
            }
        } /* for properties_map */
        env_list_clone.add("${element_key}=${element_value}")
    } /* for env_list */

    for (property in properties) {
        def updated = false
        def property_key = property.tokenize('=')[0]
        def property_value = property.tokenize('=')[1]

        // Check for null
        property_value = property_value ?: ' '

        for (element in env_list) {
            def element_key = element.tokenize('=')[0]
            def element_value = element.tokenize('=')[1]

            // mark tag as alredy present
            updated = (element_key == property_key)
        } /* for env_list */

        if (!updated) {
            env_list_clone.add("${property_key}=${property_value}")
        } /* if not updated  */
    } /* for properties_map */

    echo env_list_clone.toString()
    return env_list_clone
} /* update_environment  */
